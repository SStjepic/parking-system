package rs.ac.uns.sep.team15.bank.payment.service;

import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Currency;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.auth.model.PspPrincipal;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.bank.payment.dto.PaymentStatusResponse;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.model.FailureReason;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;

@Service
public class PaymentStatusService {

    private static final Pattern STAN = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static final String NOT_FOUND = "Transaction not found";

    private final BankTransactionRepository transactions;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    public PaymentStatusService(BankTransactionRepository transactions, AuditService audit, Clock clock,
                                PlatformTransactionManager transactionManager) {
        this.transactions = transactions;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public PaymentStatusResponse status(PspPrincipal principal, String merchantId, String stan,
                                        String pspTimestamp) {
        if (principal == null) {
            throw new UnauthorizedException("Unauthorized");
        }
        if (stan == null || !STAN.matcher(stan).matches()) {
            throw new BadRequestException("Invalid STAN");
        }
        if (pspTimestamp == null) {
            throw new BadRequestException("Invalid PSP timestamp");
        }
        Instant timestamp;
        try {
            timestamp = Instant.parse(pspTimestamp);
        } catch (DateTimeParseException e) {
            throw new BadRequestException("Invalid PSP timestamp");
        }
        if (merchantId == null || !principal.merchantId().equals(merchantId)) {
            throw new NotFoundException(NOT_FOUND);
        }

        Instant now = clock.instant();
        return tx.execute(status -> {
            BankTransaction transaction = transactions
                    .findByMerchantIdAndStanAndPspTimestamp(principal.id(), stan, timestamp)
                    .orElseThrow(() -> new NotFoundException(NOT_FOUND));
            audit.record(AuditActor.merchant(principal.merchantId()), AuditAction.PAYMENT_STATUS_QUERIED,
                    transaction.getId().toString());
            return toResponse(principal.merchantId(), transaction, now);
        });
    }

    public PaymentStatusResponse toResponse(String merchantId, BankTransaction transaction, Instant now) {
        boolean lapsed = transaction.getStatus() == BankTransactionStatus.CREATED
                && !transaction.isUsed()
                && !transaction.getExpiresAt().isAfter(now);
        String status = lapsed ? BankTransactionStatus.EXPIRED.name() : transaction.getStatus().name();
        FailureReason reason = lapsed ? FailureReason.FORM_EXPIRED : transaction.getFailureReason();

        int digits = Currency.getInstance(transaction.getCurrency()).getDefaultFractionDigits();
        return new PaymentStatusResponse(
                merchantId,
                transaction.getStan(),
                transaction.getPspTimestamp().toString(),
                status,
                transaction.getGlobalTransactionId(),
                transaction.getAcquirerTimestamp() == null ? null : transaction.getAcquirerTimestamp().toString(),
                transaction.getAmount().setScale(digits, RoundingMode.HALF_UP).toPlainString(),
                transaction.getCurrency(),
                transaction.getAmountRsd().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                FailureReasonView.coarse(reason),
                transaction.getStatus().name());
    }
}