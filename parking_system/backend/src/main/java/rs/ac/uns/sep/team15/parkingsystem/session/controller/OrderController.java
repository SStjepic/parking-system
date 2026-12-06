package rs.ac.uns.sep.team15.parkingsystem.session.controller;

import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.auth.AuthenticatedUser;
import rs.ac.uns.sep.team15.parkingsystem.common.dto.PageResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.OrderResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.PaymentResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.service.OrderService;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @GetMapping
    PageResponse<PaymentResponse> list(@AuthenticationPrincipal AuthenticatedUser user, Pageable pageable) {
        return orderService.list(user.id(), pageable);
    }

    /** The return pages show this, never the URL the PSP sent the browser to. */
    @GetMapping("/{merchantOrderId}")
    OrderResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID merchantOrderId) {
        return orderService.get(user.id(), merchantOrderId);
    }
}
