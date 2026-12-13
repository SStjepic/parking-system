package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.OrderResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.repository.ParkingOrderRepository;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final ParkingOrderRepository orders;

    /** Someone else's order is 404, like an unknown one. */
    @Transactional(readOnly = true)
    public OrderResponse get(UUID userId, UUID merchantOrderId) {
        return orders.findByMerchantOrderIdAndUserId(merchantOrderId, userId)
                .map(OrderResponse::of)
                .orElseThrow(() -> new NotFoundException("Order not found"));
    }
}
