package rs.ac.uns.sep.team15.bank.employee.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.sep.team15.bank.employee.dto.ChangePasswordRequest;
import rs.ac.uns.sep.team15.bank.employee.dto.LoginRequest;
import rs.ac.uns.sep.team15.bank.employee.dto.TokenResponse;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.service.EmployeeAuthService;

@RestController
@RequestMapping("/api/employee/auth")
public class EmployeeAuthController {

    private final EmployeeAuthService auth;

    public EmployeeAuthController(EmployeeAuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/login")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return noStore(TokenResponse.of(auth.login(request.email(), request.password())));
    }

    @PostMapping("/password")
    public ResponseEntity<TokenResponse> changePassword(@AuthenticationPrincipal EmployeePrincipal principal,
                                                        @Valid @RequestBody ChangePasswordRequest request) {
        return noStore(TokenResponse.of(
                auth.changePassword(principal, request.currentPassword(), request.newPassword())));
    }

    private static ResponseEntity<TokenResponse> noStore(TokenResponse body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}