package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import rs.ac.uns.sep.team15.parkingsystem.session.model.OrderStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingOrder;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingRefundRequest;
import rs.ac.uns.sep.team15.parkingsystem.session.model.RefundRequestStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingRefundRequestRepository;

@Service
@RequiredArgsConstructor
@Slf4j
public class RefundOutboxService {

    private static final int BATCH_SIZE = 20;
    private static final Duration LEASE = Duration.ofMinutes(1);
    private static final Duration INITIAL_BACKOFF = Duration.ofSeconds(10);
    private static final Duration MAX_BACKOFF = Duration.ofHours(1);

    private final ParkingRefundRequestRepository requests;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(ParkingOrder order, Instant now) {
        if (order.getStatus() != OrderStatus.REFUND_PENDING) {
            throw new IllegalStateException("Only a REFUND_PENDING order can enqueue a refund request");
        }
        if (!requests.existsByOrderId(order.getId())) {
            requests.save(ParkingRefundRequest.create(order, now));
        }
    }

    @Transactional
    public List<RefundJob> claimBatch() {
        Instant now = clock.instant();
        List<UUID> ids = requests.findDueIds(RefundRequestStatus.PENDING, now, PageRequest.of(0, BATCH_SIZE));
        if (ids.isEmpty()) {
            return List.of();
        }

        List<RefundJob> jobs = new ArrayList<>();
        for (ParkingRefundRequest request : requests.lockDue(ids,
                RefundRequestStatus.PENDING, now)) {
            request.lease(now, LEASE);
            jobs.add(new RefundJob(request.getId(), request.getOrder().getMerchantOrderId()));
        }
        return jobs;
    }

    @Transactional
    public void markSubmitted(UUID id, Integer httpStatus) {
        requests.findById(id).filter(request -> request.getStatus() == RefundRequestStatus.PENDING)
                .ifPresent(request -> request.submitted(clock.instant(), httpStatus));
    }

    @Transactional
    public void retry(UUID id, Integer httpStatus, String error) {
        requests.findById(id).filter(request -> request.getStatus() == RefundRequestStatus.PENDING).ifPresent(request -> {
            Instant now = clock.instant();
            Duration delay = INITIAL_BACKOFF.multipliedBy(1L << Math.min(request.getAttempts() - 1, 8));
            request.retry(now.plus(delay.compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : delay), httpStatus, error);
        });
    }

    @Transactional
    public void fail(UUID id, Integer httpStatus, String error) {
        requests.findById(id).filter(request -> request.getStatus() == RefundRequestStatus.PENDING)
                .ifPresent(request -> {
                    request.fail(httpStatus, error);
                    log.error("ALERT: refund request {} for order {} was rejected and needs review", id,
                            request.getOrder().getMerchantOrderId());
                });
    }
}