package rs.ac.uns.sep.team15.bank.payment.service;

import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.callback.service.CallbackOutboxService;
import rs.ac.uns.sep.team15.bank.card.model.Card;
import rs.ac.uns.sep.team15.bank.card.validation.CardExpiry;
import rs.ac.uns.sep.team15.bank.card.validation.CardHolderName;
import rs.ac.uns.sep.team15.bank.card.validation.CardInput;
import rs.ac.uns.sep.team15.bank.card.validation.CardInputValidator;
import rs.ac.uns.sep.team15.bank.card.repository.CardRepository;
import rs.ac.uns.sep.team15.bank.common.exception.GoneException;
import rs.ac.uns.sep.team15.bank.common.exception.InternalServerErrorException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.common.exception.ValidationFailedException;
import rs.ac.uns.sep.team15.bank.crypto.service.CvvService;
import rs.ac.uns.sep.team15.bank.crypto.service.PanHashService;
import rs.ac.uns.sep.team15.bank.payment.dto.CardPaymentResult;
import rs.ac.uns.sep.team15.bank.payment.dto.PaymentFormView;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.model.FailureReason;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;


@Service
public class CardPaymentService {

    private static final Logger log = LoggerFactory.getLogger(CardPaymentService.class);
    private static final List<String> ACCEPTED_BRANDS = List.of("VISA", "MASTERCARD", "DINACARD");
    private static final String NOT_FOUND = "Payment form not found";
    private static final String GONE = "Payment form is no longer valid";

    private final BankTransactionRepository transactions;
    private final CardRepository cards;
    private final AccountRepository accounts;
    private final PanHashService panHashService;
    private final CvvService cvvService;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final CallbackOutboxService callbacks;

    public CardPaymentService(BankTransactionRepository transactions, CardRepository cards,
                              AccountRepository accounts, PanHashService panHashService, CvvService cvvService,
                              AuditService audit,CallbackOutboxService callbacks, Clock clock, PlatformTransactionManager transactionManager) {
        this.transactions = transactions;
        this.cards = cards;
        this.accounts = accounts;
        this.panHashService = panHashService;
        this.cvvService = cvvService;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.callbacks = callbacks;
    }

    public PaymentFormView describe(String paymentId) {
        return tx.execute(status -> {
            BankTransaction transaction = findOpen(paymentId, clock.instant());
            audit.record(AuditActor.anonymous(), AuditAction.PAYMENT_FORM_VIEWED, transaction.getId().toString());
            int digits = Currency.getInstance(transaction.getCurrency()).getDefaultFractionDigits();
            return new PaymentFormView(
                    transaction.getPayeeAccount().getCustomer().getFullName(),
                    transaction.getAmount().setScale(digits, RoundingMode.HALF_UP).toPlainString(),
                    transaction.getCurrency(),
                    transaction.getAmountRsd().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                    transaction.getExchangeRate().toPlainString(),
                    transaction.getExpiresAt().toString(),
                    ACCEPTED_BRANDS,
                    transaction.getMethod().name());
        });
    }

    public CardPaymentResult pay(String paymentId, CardInput input) {
        Instant now = clock.instant();
        BankTransaction found = findOpen(paymentId, now);
        if (found.getMethod() != rs.ac.uns.sep.team15.bank.payment.model.BankPaymentMethod.CARD) {
            throw new NotFoundException(NOT_FOUND);
        }

        Map<String, String> errors = CardInputValidator.validate(input, YearMonth.now(clock));
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }

        UUID id = found.getId();
        Integer claimed = tx.execute(status -> {
            int rows = transactions.claimAttempt(id, now, BankTransactionStatus.CREATED);
            if (rows == 1) {
                audit.record(AuditActor.anonymous(), AuditAction.CARD_SUBMITTED, id.toString());
            }
            return rows;
        });
        if (claimed == null || claimed == 0) {
            throw new GoneException(GONE);
        }

        try {
            return tx.execute(status -> verifyAndReserve(id, input, now));
        } catch (RuntimeException e) {
            log.error("Card payment for transaction {} failed unexpectedly ({})", id,
                    e.getClass().getSimpleName());
            markFailed(id);
            throw new InternalServerErrorException("Payment could not be processed");
        }
    }

    private BankTransaction findOpen(String paymentId, Instant now) {
        if (paymentId == null || paymentId.length() > 64) {
            throw new NotFoundException(NOT_FOUND);
        }
        BankTransaction transaction = transactions.findByPaymentId(paymentId)
                .orElseThrow(() -> new NotFoundException(NOT_FOUND));
        boolean open = transaction.getStatus() == BankTransactionStatus.CREATED
                && !transaction.isUsed()
                && transaction.getExpiresAt().isAfter(now);
        if (!open) {
            throw new GoneException(GONE);
        }
        return transaction;
    }

    private CardPaymentResult verifyAndReserve(UUID id, CardInput input, Instant now) {
        BankTransaction transaction = transactions.findById(id)
                .orElseThrow(() -> new IllegalStateException("Transaction disappeared"));
        String pan = CardInputValidator.normalizePan(input.pan());
        YearMonth enteredExpiry = CardExpiry.parse(input.expiry())
                .orElseThrow(() -> new IllegalStateException("Expiry was validated before"));

        FailureReason failure = null;
        Account payer = null;
        Optional<Card> card = cards.findByPanHash(panHashService.hash(pan));
        if (card.isEmpty()) {
            failure = FailureReason.INVALID_CARD;
        } else {
            Card stored = card.get();
            payer = stored.getAccount();
            YearMonth storedExpiry = YearMonth.of(stored.getExpiryYear(), stored.getExpiryMonth());
            if (!storedExpiry.equals(enteredExpiry)) {
                failure = FailureReason.INVALID_CARD;
            } else if (!CardExpiry.isUsable(storedExpiry, YearMonth.now(clock))) {
                failure = FailureReason.CARD_EXPIRED;
            } else if (!cvvService.verify(pan, stored.getExpiryMonth(), stored.getExpiryYear(),
                    input.securityCode())) {
                failure = FailureReason.INVALID_CVV;
            } else if (!CardHolderName.matches(input.cardHolderName(), stored.getCardholderName())) {
                failure = FailureReason.HOLDER_NAME_MISMATCH;
            }
        }

        if (failure == null && accounts.reserve(payer.getId(), transaction.getAmountRsd()) == 0) {
            failure = FailureReason.INSUFFICIENT_FUNDS;
        }

        if (payer != null) {
            transaction.setPayerAccount(payer);
        }
        if (failure == null) {
            transaction.setGlobalTransactionId(UUID.randomUUID().toString());
            transaction.setAcquirerTimestamp(now);
            transaction.changeStatus(BankTransactionStatus.RESERVED);
            audit.record(AuditActor.anonymous(), AuditAction.FUNDS_RESERVED, id.toString());
        } else {
            transaction.setFailureReason(failure);
            transaction.changeStatus(BankTransactionStatus.FAILED);
            audit.record(AuditActor.anonymous(), AuditAction.PAYMENT_FAILED, id.toString());
        }
        transactions.save(transaction);
        callbacks.enqueue(transaction);
        return result(transaction, failure);
    }

    private CardPaymentResult result(BankTransaction transaction, FailureReason failure) {
        String redirect = UriComponentsBuilder.fromUriString(transaction.getReturnUrl())
                .queryParam("stan", transaction.getStan())
                .build().toUriString();
        if (failure == null) {
            return new CardPaymentResult(CardPaymentResult.SUCCESS, null, redirect);
        }
        String reason = failure == FailureReason.INSUFFICIENT_FUNDS
                ? CardPaymentResult.INSUFFICIENT_FUNDS
                : CardPaymentResult.CARD_DATA;
        return new CardPaymentResult(CardPaymentResult.FAILED, reason, redirect);
    }

    private void markFailed(UUID id) {
        try {
            tx.executeWithoutResult(status -> transactions.findById(id).ifPresent(transaction -> {
                if (transaction.getStatus() == BankTransactionStatus.CREATED) {
                    transaction.setFailureReason(FailureReason.INTERNAL_ERROR);
                    transaction.changeStatus(BankTransactionStatus.FAILED);
                    transactions.save(transaction);
                    callbacks.enqueue(transaction);
                    audit.record(AuditActor.system(), AuditAction.PAYMENT_FAILED, id.toString());
                }
            }));
        } catch (RuntimeException e) {
            log.error("Could not mark transaction {} as failed", id, e);
        }
    }
}
