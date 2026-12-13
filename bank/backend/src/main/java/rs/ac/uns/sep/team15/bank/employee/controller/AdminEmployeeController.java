package rs.ac.uns.sep.team15.bank.employee.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.sep.team15.bank.employee.dto.CreateEmployeeRequest;
import rs.ac.uns.sep.team15.bank.employee.dto.CreatedEmployeeResponse;
import rs.ac.uns.sep.team15.bank.employee.dto.EmployeeAdminView;
import rs.ac.uns.sep.team15.bank.employee.dto.TemporaryPasswordResponse;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.service.EmployeeAdminService;

@RestController
@RequestMapping("/api/admin/employees")
public class AdminEmployeeController {

    private static final String STEP_UP_HEADER = "X-Step-Up-Code";

    private final EmployeeAdminService employees;

    public AdminEmployeeController(EmployeeAdminService employees) {
        this.employees = employees;
    }

    @GetMapping
    public ResponseEntity<List<EmployeeAdminView>> list() {
        return noStore(employees.list());
    }

    @PostMapping
    public ResponseEntity<CreatedEmployeeResponse> create(
            @AuthenticationPrincipal EmployeePrincipal admin,
            @RequestHeader(value = STEP_UP_HEADER, required = false) String code,
            @Valid @RequestBody CreateEmployeeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(employees.create(admin, code, request));
    }

    @PostMapping("/{employeeId}/deactivate")
    public ResponseEntity<Void> deactivate(@AuthenticationPrincipal EmployeePrincipal admin,
                                           @RequestHeader(value = STEP_UP_HEADER, required = false) String code,
                                           @PathVariable UUID employeeId) {
        employees.deactivate(admin, code, employeeId);
        return noStore();
    }

    @PostMapping("/{employeeId}/activate")
    public ResponseEntity<Void> activate(@AuthenticationPrincipal EmployeePrincipal admin,
                                         @RequestHeader(value = STEP_UP_HEADER, required = false) String code,
                                         @PathVariable UUID employeeId) {
        employees.activate(admin, code, employeeId);
        return noStore();
    }

    @PostMapping("/{employeeId}/password-reset")
    public ResponseEntity<TemporaryPasswordResponse> resetPassword(
            @AuthenticationPrincipal EmployeePrincipal admin,
            @RequestHeader(value = STEP_UP_HEADER, required = false) String code,
            @PathVariable UUID employeeId) {
        return noStore(employees.resetPassword(admin, code, employeeId));
    }

    @PostMapping("/{employeeId}/mfa-reset")
    public ResponseEntity<Void> resetMfa(@AuthenticationPrincipal EmployeePrincipal admin,
                                         @RequestHeader(value = STEP_UP_HEADER, required = false) String code,
                                         @PathVariable UUID employeeId) {
        employees.resetMfa(admin, code, employeeId);
        return noStore();
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    private static ResponseEntity<Void> noStore() {
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}