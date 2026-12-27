package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.ServiceUnavailableException;
import rs.ac.uns.sep.team15.parkingsystem.payment.client.PspClient;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingOrderRepository;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentReconciliationService {
    private static final int BATCH_SIZE = 25;
    private static final List<OrderStatus> OPEN = List.of(OrderStatus.CREATED, OrderStatus.PENDING_PAYMENT);

    private final ParkingOrderRepository orders;
    private final PspClient psp;
    private final PaymentLifecycleService lifecycle;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private UUID cursor;

    public void reconcile() {
        var batch = orders.findMerchantIdsForStatusCheck(OPEN, cursor == null,
                cursor == null ? new UUID(0, 0) : cursor, PageRequest.ofSize(BATCH_SIZE));
        for (UUID id : batch) {
            try {
                psp.status(id).filter(snapshot -> snapshot.status().isFinal()).ifPresent(snapshot -> {
                    var result = new PaymentResult(snapshot.pspTransactionId(), snapshot.status(),
                            new Money(snapshot.amount(), snapshot.currency()), snapshot.occurredAt(),
                            "PSP status query", clock.instant());
                    transactions.executeWithoutResult(tx -> orders.findLockedByMerchantOrderId(id)
                            .ifPresent(order -> lifecycle.applyPayment(order, result)));
                });
            } catch (ServiceUnavailableException e) {
                log.warn("PSP status unavailable for order {}", id);
                cursor = batch.size() < BATCH_SIZE && id.equals(batch.getLast()) ? null : id;
                return;
            } catch (RuntimeException e) {
                log.error("Payment reconciliation failed for order {}", id, e);
            }
        }
        cursor = batch.size() == BATCH_SIZE ? batch.getLast() : null;
    }
}
