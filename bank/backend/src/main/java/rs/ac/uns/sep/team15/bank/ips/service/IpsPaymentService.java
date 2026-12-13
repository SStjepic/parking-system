package rs.ac.uns.sep.team15.bank.ips.service;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import java.util.Comparator;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerPrincipal;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerTokenPhase;
import rs.ac.uns.sep.team15.bank.common.exception.ForbiddenException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.callback.service.CallbackOutboxService;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.common.exception.GoneException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.ips.dto.IpsPayment;
import rs.ac.uns.sep.team15.bank.ips.dto.IpsPreview;
import rs.ac.uns.sep.team15.bank.ips.validation.IpsPayload;
import rs.ac.uns.sep.team15.bank.payment.model.BankPaymentMethod;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransaction;
import rs.ac.uns.sep.team15.bank.payment.model.BankTransactionStatus;
import rs.ac.uns.sep.team15.bank.payment.model.FailureReason;
import rs.ac.uns.sep.team15.bank.payment.repository.BankTransactionRepository;

@Service
public class IpsPaymentService {
    public record QrView(String payload, String expiresAt) { }
    public record QrStatus(String status, String redirectUrl) { }

    private final BankTransactionRepository transactions;
    private final AccountRepository accounts;
    private final CallbackOutboxService callbacks;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    public IpsPaymentService(BankTransactionRepository transactions, AccountRepository accounts,
            CallbackOutboxService callbacks, AuditService audit,
            Clock clock, PlatformTransactionManager manager) {
        this.transactions = transactions;
        this.accounts = accounts;
        this.callbacks = callbacks;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
    }

    public QrView qr(String paymentId) {
        return tx.execute(ignored -> {
            var payment = find(paymentId);
            requireOpen(payment);
            return new QrView(payment.getIpsPayload(), payment.getExpiresAt().toString());
        });
    }

    public QrStatus publicStatus(String paymentId) {
        return tx.execute(ignored -> {
            var payment = find(paymentId);
            var status = payment.getStatus();
            if (status == BankTransactionStatus.CREATED && !payment.getExpiresAt().isAfter(clock.instant())) {
                status = BankTransactionStatus.EXPIRED;
            }
            String redirect = org.springframework.web.util.UriComponentsBuilder.fromUriString(payment.getReturnUrl())
                    .queryParam("stan", payment.getStan()).build().toUriString();
            return new QrStatus(status.name(), redirect);
        });
    }

    public IpsPreview preview(CustomerPrincipal principal, String payload) {
        var fields = IpsPayload.validate(payload);
        if (!fields.containsKey("RO")) throw new BadRequestException("Payment reference is required");
        return tx.execute(ignored -> {
            Account payer = requireAccount(principal);
            var payment = transactions.findByIpsReference(fields.get("RO")).orElseThrow(this::notFound);
            requireQr(payment);
            requireOpen(payment);
            if (!payload.equals(payment.getIpsPayload())) {
                throw new BadRequestException("QR data does not match the payment");
            }
            return view(payment, payer);
        });
    }

    public IpsPayment confirm(CustomerPrincipal principal, String paymentId, String requestId) {
        if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,100}")) {
            throw new BadRequestException("Invalid payment request identifier");
        }
        return tx.execute(ignored -> {
            Account payer = requireAccount(principal);
            UUID customerId = payer.getCustomer().getId();
            var payment = transactions.lockByPaymentId(paymentId).orElseThrow(this::notFound);
            requireQr(payment);
            var replay = transactions.findByIpsCustomerIdAndIpsRequestId(customerId, requestId);
            if (replay.isPresent() && !replay.get().getId().equals(payment.getId())) {
                throw new ConflictException("Request identifier is already used for another payment");
            }
            if (payment.isUsed()) {
                if (!Objects.equals(payment.getIpsCustomerId(), customerId)) {
                    throw new ConflictException("Payment is no longer available");
                }
                return result(payment, payer);
            }
            requireOpen(payment);
            IpsPayload.validate(payment.getIpsPayload());
            payment.setUsed(true);
            payment.setPayerAccount(payer);
            payment.setIpsCustomerId(customerId);
            payment.setIpsRequestId(requestId);
            if (accounts.reserve(payer.getId(), payment.getAmountRsd()) == 1) {
                payment.setGlobalTransactionId(UUID.randomUUID().toString());
                payment.setAcquirerTimestamp(clock.instant());
                payment.changeStatus(BankTransactionStatus.RESERVED);
                audit.record(AuditActor.customer(customerId.toString()), AuditAction.FUNDS_RESERVED, payment.getId().toString());
            } else {
                payment.setFailureReason(FailureReason.INSUFFICIENT_FUNDS);
                payment.changeStatus(BankTransactionStatus.FAILED);
                audit.record(AuditActor.customer(customerId.toString()), AuditAction.PAYMENT_FAILED, payment.getId().toString());
            }
            transactions.saveAndFlush(payment);
            callbacks.enqueue(payment);
            return result(payment, payer);
        });
    }

    public IpsPayment status(CustomerPrincipal principal, String paymentId) {
        return tx.execute(ignored -> {
            Account payer = requireAccount(principal);
            var payment = find(paymentId);
            if (!Objects.equals(payment.getIpsCustomerId(), payer.getCustomer().getId())) throw notFound();
            return result(payment, payer);
        });
    }

    private Account requireAccount(CustomerPrincipal principal) {
        if (principal == null || principal.phase() != CustomerTokenPhase.FULL) throw new ForbiddenException();
        return accounts.findByCustomerId(principal.id()).stream()
                .filter(account -> "RSD".equals(account.getCurrency()))
                .min(Comparator.comparing(Account::getAccountNumber))
                .orElseThrow(() -> new NotFoundException("No RSD payment account is available"));
    }

    private BankTransaction find(String paymentId) {
        if (paymentId == null || paymentId.length() > 64) throw notFound();
        var payment = transactions.findByPaymentId(paymentId).orElseThrow(this::notFound);
        requireQr(payment);
        return payment;
    }

    private void requireQr(BankTransaction payment) {
        if (payment.getMethod() != BankPaymentMethod.QR || payment.getIpsPayload() == null) throw notFound();
    }

    private void requireOpen(BankTransaction payment) {
        if (payment.getStatus() != BankTransactionStatus.CREATED || payment.isUsed()
                || !payment.getExpiresAt().isAfter(clock.instant())) throw new GoneException("Payment is no longer available");
    }

    private IpsPreview view(BankTransaction payment, Account payer) {
        var fields = IpsPayload.validate(payment.getIpsPayload());
        return new IpsPreview(payment.getPaymentId(), fields.get("N"), fields.get("R"),
                payment.getAmountRsd().setScale(2).toPlainString(), "RSD", fields.get("S"), fields.get("RO"),
                payer.getAccountNumber(), payment.getExpiresAt().toString());
    }

    private IpsPayment result(BankTransaction payment, Account payer) {
        IpsPreview preview = view(payment, payment.getPayerAccount() == null ? payer : payment.getPayerAccount());
        String status = switch (payment.getStatus()) {
            case CREATED -> "PENDING";
            case RESERVED -> "SUCCESS";
            default -> "FAILED";
        };
        String message = switch (payment.getStatus()) {
            case RESERVED -> "Payment confirmed";
            case CREATED -> "Payment is pending";
            case REVERSED -> "The reservation has been released";
            case EXPIRED -> "Payment has expired";
            case FAILED -> "Payment was declined";
        };
        return new IpsPayment(preview.previewId(), preview.recipientName(), preview.recipientAccount(), preview.amount(),
                preview.currency(), preview.purpose(), preview.reference(), preview.payerAccount(), preview.expiresAt(),
                payment.getPaymentId(), status, message);
    }

    private NotFoundException notFound() { return new NotFoundException("QR payment not found"); }
}
