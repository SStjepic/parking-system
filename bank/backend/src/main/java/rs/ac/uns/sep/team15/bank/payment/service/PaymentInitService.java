package rs.ac.uns.sep.team15.bank.payment.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Comparator;
import java.util.Currency;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.auth.model.PspPrincipal;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.validation.TaxIdValidator;
import rs.ac.uns.sep.team15.bank.foreign.exchange.service.Conversion;
import rs.ac.uns.sep.team15.bank.foreign.exchange.service.CurrencyConversionService;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;
import rs.ac.uns.sep.team15.bank.ips.validation.IpsPayload;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentRequest;
import rs.ac.uns.sep.team15.bank.payment.dto.InitPaymentResponse;
import rs.ac.uns.sep.team15.bank.payment.dto.InitResult;
import rs.ac.uns.sep.team15.bank.payment.model.BankPaymentMethod;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;


@Service
public class PaymentInitService {

    public static final String SELLER_NOT_IDENTIFIED = "Seller could not be identified";

    private static final Pattern STAN = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static final Pattern AMOUNT = Pattern.compile("\\d{1,13}(\\.\\d{1,6})?");
    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");
    private static final int PAYMENT_ID_BYTES = 32;

    private record ValidRequest(BigDecimal amount, String currency, String stan, Instant pspTimestamp,
                                BankPaymentMethod method, String taxId, String returnUrl) {
    }

    private final BankTransactionRepository transactions;
    private final MerchantRepository merchants;
    private final BankCustomerRepository customers;
    private final AccountRepository accounts;
    private final CurrencyConversionService conversion;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final String formBaseUrl;
    private final Duration ttl;
    private final SecureRandom random = new SecureRandom();

    public PaymentInitService(BankTransactionRepository transactions, MerchantRepository merchants,
                              BankCustomerRepository customers, AccountRepository accounts,
                              CurrencyConversionService conversion, AuditService audit, Clock clock,
                              PlatformTransactionManager transactionManager,
                              @Value("${app.payment.form-base-url}") String formBaseUrl,
                              @Value("${app.payment.ttl-minutes}") long ttlMinutes) {
        if (formBaseUrl == null || !ReturnUrlValidator.isValid(formBaseUrl)) {
            throw new IllegalStateException("app.payment.form-base-url must be an absolute http(s) URL");
        }
        if (ttlMinutes < 1 || ttlMinutes > 60) {
            throw new IllegalStateException("app.payment.ttl-minutes must be between 1 and 60");
        }
        this.transactions = transactions;
        this.merchants = merchants;
        this.customers = customers;
        this.accounts = accounts;
        this.conversion = conversion;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.formBaseUrl = formBaseUrl.endsWith("/") ? formBaseUrl.substring(0, formBaseUrl.length() - 1) : formBaseUrl;
        this.ttl = Duration.ofMinutes(ttlMinutes);
    }

    public InitResult initialize(PspPrincipal principal, InitPaymentRequest request) {
        ValidRequest valid = validate(principal, request);
        try {
            return tx.execute(status -> createOrReplay(principal, valid));
        } catch (DataIntegrityViolationException e) {
            // A parallel request with the same key won the race: answer with what it stored.
            InitResult replay = tx.execute(status -> replayOnly(principal, valid));
            if (replay == null) {
                throw e;
            }
            return replay;
        }
    }

    private InitResult createOrReplay(PspPrincipal principal, ValidRequest valid) {
        Optional<BankTransaction> existing = find(principal, valid);
        if (existing.isPresent()) {
            return new InitResult(respond(requireSameRequest(existing.get(), valid)), false);
        }

        BankCustomer seller = customers.findByTaxId(valid.taxId())
                .filter(customer -> customer.getCustomerType() == CustomerType.BUSINESS)
                .orElseThrow(() -> reject(principal, "SELLER_NOT_FOUND"));
        Account payee = accounts.findByCustomerId(seller.getId()).stream()
                .filter(account -> valid.method() != BankPaymentMethod.QR || "RSD".equals(account.getCurrency()))
                .min(Comparator.comparing(Account::getAccountNumber))
                .orElseThrow(() -> reject(principal, "SELLER_HAS_NO_ACCOUNT"));

        Conversion converted = conversion.convertToRsd(valid.amount(), valid.currency());

        BankTransaction transaction = new BankTransaction();
        transaction.setMerchant(merchants.getReferenceById(principal.id()));
        transaction.setPayeeAccount(payee);
        transaction.setPayeeTaxId(valid.taxId());
        transaction.setStan(valid.stan());
        transaction.setPspTimestamp(valid.pspTimestamp());
        transaction.setAmount(valid.amount());
        transaction.setCurrency(valid.currency());
        transaction.setMethod(valid.method());
        String paymentId = newPaymentId();
        transaction.setPaymentId(paymentId);
        transaction.setPaymentUrl(formBaseUrl + "/" + paymentId);
        transaction.setReturnUrl(valid.returnUrl());
        transaction.setExpiresAt(clock.instant().plus(ttl).truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        transaction.setAmountRsd(converted.amountRsd());
        transaction.setExchangeRate(converted.rate());

        if (valid.method() == BankPaymentMethod.QR) {
            StringBuilder reference = new StringBuilder("00");
            for (int i = 0; i < 20; i++) reference.append(random.nextInt(10));
            transaction.setIpsReference(reference.toString());
            transaction.setIpsPayload(IpsPayload.generate(
                    payee.getAccountNumber(), seller.getFullName(), converted.amountRsd(), reference.toString()));
        }

        BankTransaction saved = transactions.saveAndFlush(transaction);
        audit.record(AuditActor.merchant(principal.merchantId()), AuditAction.PAYMENT_INITIATED,
                saved.getId().toString());
        return new InitResult(respond(saved), true);
    }

    private InitResult replayOnly(PspPrincipal principal, ValidRequest valid) {
        return find(principal, valid)
                .map(existing -> new InitResult(respond(requireSameRequest(existing, valid)), false))
                .orElse(null);
    }

    private Optional<BankTransaction> find(PspPrincipal principal, ValidRequest valid) {
        return transactions.findByMerchantIdAndStanAndPspTimestamp(principal.id(), valid.stan(), valid.pspTimestamp());
    }

    private BankTransaction requireSameRequest(BankTransaction existing, ValidRequest valid) {
        boolean same = existing.getAmount().compareTo(valid.amount()) == 0
                && existing.getCurrency().equals(valid.currency())
                && existing.getMethod() == valid.method()
                && existing.getPayeeTaxId().equals(valid.taxId())
                && Objects.equals(existing.getReturnUrl(), valid.returnUrl());
        if (!same) {
            throw new ConflictException("A transaction with this STAN and timestamp already exists with different data");
        }
        return existing;
    }

    private ValidRequest validate(PspPrincipal principal, InitPaymentRequest request) {
        if (principal == null) {
            throw new UnauthorizedException("Unauthorized");
        }
        if (request == null) {
            throw new BadRequestException("Request body is required");
        }
        if (!principal.merchantId().equals(request.merchantId())) {
            throw new BadRequestException("Merchant ID does not match the credentials");
        }
        if (request.stan() == null || !STAN.matcher(request.stan()).matches()) {
            throw new BadRequestException("Invalid STAN");
        }
        if (request.pspTimestamp() == null) {
            throw new BadRequestException("Invalid PSP timestamp");
        }
        Instant timestamp;
        try {
            timestamp = Instant.parse(request.pspTimestamp());
        } catch (DateTimeParseException e) {
            throw new BadRequestException("Invalid PSP timestamp");
        }
        if (request.amount() == null || !AMOUNT.matcher(request.amount()).matches()) {
            throw new BadRequestException("Invalid amount");
        }
        String currency = request.currency() == null ? "" : request.currency().trim().toUpperCase(Locale.ROOT);
        if (!CURRENCY.matcher(currency).matches()) {
            throw new BadRequestException("Invalid currency");
        }
        BankPaymentMethod method = parseMethod(request.method());
        if (!ReturnUrlValidator.isValid(request.returnUrl())) {
            throw new BadRequestException("Invalid return URL");
        }
        String taxId = TaxIdValidator.normalize(request.sellerTaxId());
        if (!TaxIdValidator.isValid(taxId)) {
            throw reject(principal, "INVALID_TAX_ID");
        }
        return new ValidRequest(new BigDecimal(request.amount()), currency, request.stan(), timestamp, method,
                taxId, request.returnUrl());
    }

    private static BankPaymentMethod parseMethod(String value) {
        if ("CARD".equals(value)) {
            return BankPaymentMethod.CARD;
        }
        if ("QR".equals(value)) return BankPaymentMethod.QR;
        throw new BadRequestException("Payment method is not supported");
    }


    private BadRequestException reject(PspPrincipal principal, String reason) {
        audit.recordInNewTransaction(AuditActor.merchant(principal.merchantId()),
                AuditAction.PAYMENT_INIT_REJECTED, reason);
        return new BadRequestException(SELLER_NOT_IDENTIFIED);
    }

    private String newPaymentId() {
        byte[] bytes = new byte[PAYMENT_ID_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private InitPaymentResponse respond(BankTransaction transaction) {
        int digits = Currency.getInstance(transaction.getCurrency()).getDefaultFractionDigits();
        return new InitPaymentResponse(
                transaction.getPaymentId(),
                transaction.getPaymentUrl(),
                transaction.getStatus().name(),
                transaction.getExpiresAt().toString(),
                transaction.getAmount().setScale(digits, RoundingMode.HALF_UP).toPlainString(),
                transaction.getCurrency(),
                transaction.getAmountRsd().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                transaction.getExchangeRate().toPlainString());
    }
}
