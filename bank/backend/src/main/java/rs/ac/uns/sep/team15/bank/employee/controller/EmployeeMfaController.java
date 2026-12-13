package rs.ac.uns.sep.team15.bank.employee.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.sep.team15.bank.employee.dto.MfaCodeRequest;
import rs.ac.uns.sep.team15.bank.employee.dto.MfaSetupResponse;
import rs.ac.uns.sep.team15.bank.employee.dto.TokenResponse;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.service.EmployeeMfaService;

@RestController
@RequestMapping("/api/employee/auth/mfa")
public class EmployeeMfaController {

    private final EmployeeMfaService mfa;

    public EmployeeMfaController(EmployeeMfaService mfa) {
        this.mfa = mfa;
    }

    @PostMapping("/setup")
    public ResponseEntity<MfaSetupResponse> setup(@AuthenticationPrincipal EmployeePrincipal principal) {
        return noStore(mfa.setup(principal));
    }

    @PostMapping("/confirm")
    public ResponseEntity<TokenResponse> confirm(@AuthenticationPrincipal EmployeePrincipal principal,
                                                 @Valid @RequestBody MfaCodeRequest request) {
        return noStore(TokenResponse.of(mfa.confirm(principal, request.code())));
    }

    @PostMapping("/verify")
    public ResponseEntity<TokenResponse> verify(@AuthenticationPrincipal EmployeePrincipal principal,
                                                @Valid @RequestBody MfaCodeRequest request) {
        return noStore(TokenResponse.of(mfa.verify(principal, request.code())));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}