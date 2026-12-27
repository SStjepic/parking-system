package rs.ac.uns.sep.team15.psp.admin;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.admin.dto.CreateMerchantRequest;
import rs.ac.uns.sep.team15.psp.auth.AuthenticatedUser;
import rs.ac.uns.sep.team15.psp.merchant.MerchantResponse;
import rs.ac.uns.sep.team15.psp.merchant.MerchantService;

@RestController
@RequestMapping("/api/admin/merchants")
@RequiredArgsConstructor
public class AdminMerchantController {

    private final MerchantService merchantService;

    @PostMapping
    ResponseEntity<MerchantResponse> createMerchant(@Valid @RequestBody CreateMerchantRequest request,
            @AuthenticationPrincipal AuthenticatedUser user, HttpServletRequest servletRequest) {
        MerchantResponse created = merchantService.createMerchant(request.name(), request.email(),
                user.id(), user.email(), servletRequest.getRemoteAddr(), request.taxId());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }
}