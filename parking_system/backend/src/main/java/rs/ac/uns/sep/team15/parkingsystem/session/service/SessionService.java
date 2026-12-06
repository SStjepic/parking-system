package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.common.dto.PageResponse;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.PaymentResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.SessionDetailResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.SessionResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.model.ParkingSession;
import rs.ac.uns.sep.team15.parkingsystem.session.model.SessionStatus;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingOrderRepository;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingSessionRepository;

/** Every query is scoped by the caller, so another user's session is 404 like an unknown one. */
@Service
@RequiredArgsConstructor
public class SessionService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("startTime"), Sort.Order.desc("id"));

    private final ParkingSessionRepository sessions;
    private final ParkingOrderRepository orders;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<SessionResponse> active(UUID userId) {
        Instant now = Instant.now(clock);
        return sessions.findByUserIdAndStatusAndEndTimeAfterOrderByEndTimeAsc(userId, SessionStatus.ACTIVE, now).stream()
                .map(session -> SessionResponse.of(session, now))
                .toList();
    }

    /** The client's sort is ignored, so no client-chosen property reaches the query. */
    @Transactional(readOnly = true)
    public PageResponse<SessionResponse> history(UUID userId, Pageable pageable) {
        Instant now = Instant.now(clock);
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), NEWEST_FIRST);
        return PageResponse.of(sessions.findHistory(userId, now, page), session -> SessionResponse.of(session, now));
    }

    @Transactional(readOnly = true)
    public SessionDetailResponse detail(UUID userId, UUID sessionId) {
        ParkingSession session = sessions.findByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> new NotFoundException("Session not found"));
        List<PaymentResponse> sessionOrders = orders.findBySessionIdOrderByCreatedAtAscIdAsc(sessionId).stream()
                .map(PaymentResponse::of)
                .toList();
        return SessionDetailResponse.of(session, sessionOrders, Instant.now(clock));
    }
}
