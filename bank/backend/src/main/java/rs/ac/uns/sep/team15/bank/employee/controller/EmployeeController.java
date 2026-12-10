package rs.ac.uns.sep.team15.bank.employee.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.sep.team15.bank.employee.dto.EmployeeProfile;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.service.EmployeeAuthService;

@RestController
@RequestMapping("/api/employee")
public class EmployeeController {

    private final EmployeeAuthService auth;

    public EmployeeController(EmployeeAuthService auth) {
        this.auth = auth;
    }

    @GetMapping("/me")
    public ResponseEntity<EmployeeProfile> me(@AuthenticationPrincipal EmployeePrincipal principal) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(auth.profile(principal));
    }
}