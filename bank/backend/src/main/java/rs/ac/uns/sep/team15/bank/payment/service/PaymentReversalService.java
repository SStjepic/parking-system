package rs.ac.uns.sep.team15.bank.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.auth.model.PspPrincipal;
import rs.ac.uns.sep.team15.bank.callback.service.CallbackOutboxService;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.common.exception.UnauthorizedException;
import rs.ac.uns.sep.team15.bank.payment.dto.PaymentStatusResponse;
import rs.ac.uns.sep.team15.bank.payment.dto.ReversalRequest;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;


@Service
public class PaymentReversalService {

    private static final Logger log = LoggerFactory.getLogger(PaymentReversalService.class);
    private static final Pattern REASON = Pattern.compile("[A-Za-z0-9 _.-]{0,64}");
    private static final String NOT_FOUND = "Transaction not found";

    private final BankTransactionRepository transactions;
    private final AccountRepository accounts;
    private final CallbackOutboxService callbacks;
    private final PaymentStatusService statusService;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    public PaymentReversalService(BankTransactionRepository transactions, AccountRepository accounts,
                                  CallbackOutboxService callbacks, PaymentStatusService statusService,
                                  AuditService audit, Clock clock, PlatformTransactionManager transactionManager) {
        this.transactions = transactions;
        this.accounts = accounts;
        this.callbacks = callbacks;
        this.statusService = statusService;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public PaymentStatusResponse reverse(PspPrincipal principal, String globalTransactionId,
                                         ReversalRequest request) {
        if (principal == null) {
            throw new UnauthorizedException("Unauthorized");
        }
        String reason = validReason(request);
        if (globalTransactionId == null || globalTransactionId.isBlank() || globalTransactionId.length() > 64) {
            throw new NotFoundException(NOT_FOUND);
        }
        Instant now = clock.instant();

        return tx.execute(status -> {
            BankTransaction found = transactions
                    .findByMerchantIdAndGlobalTransactionId(principal.id(), globalTransactionId)
                    .orElseThrow(() -> new NotFoundException(NOT_FOUND));

            if (found.getStatus() == BankTransactionStatus.REVERSED) {
                return statusService.toResponse(principal.merchantId(), found, now);
            }
            if (found.getStatus() != BankTransactionStatus.RESERVED) {
                throw new ConflictException("Only a reserved payment can be reversed");
            }
            if (found.getPayerAccount() == null) {
                throw new IllegalStateException("A reserved transaction has no payer account");
            }
            UUID id = found.getId();
            UUID payerAccountId = found.getPayerAccount().getId();
            BigDecimal amountRsd = found.getAmountRsd();

            if (transactions.reverseOne(id, now, BankTransactionStatus.RESERVED, BankTransactionStatus.REVERSED) == 0) {
                BankTransaction current = transactions.findById(id).orElseThrow();
                if (current.getStatus() == BankTransactionStatus.REVERSED) {
                    return statusService.toResponse(principal.merchantId(), current, now);
                }
                throw new ConflictException("Only a reserved payment can be reversed");
            }
            if (accounts.release(payerAccountId, amountRsd) == 0) {
                throw new IllegalStateException("Reserved balance is lower than the amount to release");
            }

            BankTransaction reversed = transactions.findById(id).orElseThrow();
            callbacks.enqueue(reversed);
            audit.record(AuditActor.merchant(principal.merchantId()), AuditAction.PAYMENT_REVERSED, id.toString());
            log.info("Transaction {} reversed (reason: {})", id, reason.isEmpty() ? "none" : reason);
            return statusService.toResponse(principal.merchantId(), reversed, now);
        });
    }

    private static String validReason(ReversalRequest request) {
        if (request == null || request.reason() == null) {
            return "";
        }
        if (!REASON.matcher(request.reason()).matches()) {
            throw new BadRequestException("Invalid reason");
        }
        return request.reason();
    }
}