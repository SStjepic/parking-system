package rs.ac.uns.sep.team15.bank.customer.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.sep.team15.bank.customer.dto.OpenBusinessAccountRequest;
import rs.ac.uns.sep.team15.bank.customer.dto.OpenedBusinessAccountResponse;
import rs.ac.uns.sep.team15.bank.customer.service.BusinessCustomerRegistrationService;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;

@RestController
@RequestMapping("/api/employee/businesses")
public class EmployeeBusinessController {

    private final BusinessCustomerRegistrationService businesses;

    public EmployeeBusinessController(BusinessCustomerRegistrationService businesses) {
        this.businesses = businesses;
    }

    @PostMapping
    public ResponseEntity<OpenedBusinessAccountResponse> open(
            @AuthenticationPrincipal EmployeePrincipal employee,
            @Valid @RequestBody OpenBusinessAccountRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(businesses.open(employee, request));
    }
}