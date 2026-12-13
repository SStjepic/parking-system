package rs.ac.uns.sep.team15.parkingsystem.session.controller;

import java.util.List;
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
import rs.ac.uns.sep.team15.parkingsystem.session.dto.SessionDetailResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.dto.SessionResponse;
import rs.ac.uns.sep.team15.parkingsystem.session.service.SessionService;

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionService sessionService;

    @GetMapping("/active")
    List<SessionResponse> active(@AuthenticationPrincipal AuthenticatedUser user) {
        return sessionService.active(user.id());
    }

    @GetMapping("/history")
    PageResponse<SessionResponse> history(@AuthenticationPrincipal AuthenticatedUser user, Pageable pageable) {
        return sessionService.history(user.id(), pageable);
    }

    @GetMapping("/{id}")
    SessionDetailResponse detail(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return sessionService.detail(user.id(), id);
    }
}
