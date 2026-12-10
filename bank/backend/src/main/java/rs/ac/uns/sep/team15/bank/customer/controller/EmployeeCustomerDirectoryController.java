package rs.ac.uns.sep.team15.bank.customer.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.customer.dto.EmployeeCustomerDirectoryPage;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.service.EmployeeCustomerDirectoryService;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;

@RestController
@RequestMapping("/api/employee/customers")
public class EmployeeCustomerDirectoryController {

    private final EmployeeCustomerDirectoryService directory;

    public EmployeeCustomerDirectoryController(EmployeeCustomerDirectoryService directory) {
        this.directory = directory;
    }

    @GetMapping
    public ResponseEntity<EmployeeCustomerDirectoryPage> list(
            @AuthenticationPrincipal EmployeePrincipal employee,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) CustomerType type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || page > 10000 || size < 1 || size > 100 || (q != null && q.length() > 100)) {
            throw new BadRequestException("Invalid customer directory search or pagination");
        }
        String query = q == null || q.isBlank() ? null : q.trim();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(directory.list(employee, query, type, page, size));
    }
}