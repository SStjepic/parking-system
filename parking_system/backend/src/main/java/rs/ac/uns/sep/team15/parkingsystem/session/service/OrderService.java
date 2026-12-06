package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.common.dto.PageResponse;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.OrderResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.PaymentResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingOrderRepository;

@Service
@RequiredArgsConstructor
public class OrderService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final ParkingOrderRepository orders;

    /** Someone else's order is 404, like an unknown one. */
    @Transactional(readOnly = true)
    public OrderResponse get(UUID userId, UUID merchantOrderId) {
        return orders.findByMerchantOrderIdAndUserId(merchantOrderId, userId)
                .map(OrderResponse::of)
                .orElseThrow(() -> new NotFoundException("Order not found"));
    }

    /** Every order of the caller, failed and cancelled ones too. The client's sort is ignored. */
    @Transactional(readOnly = true)
    public PageResponse<PaymentResponse> list(UUID userId, Pageable pageable) {
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), NEWEST_FIRST);
        return PageResponse.of(orders.findByUserId(userId, page), PaymentResponse::of);
    }
}
