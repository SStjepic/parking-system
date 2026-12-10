package rs.ac.uns.sep.team15.bank.account.controller;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestMapping;

import jakarta.validation.Valid;
import rs.ac.uns.sep.team15.bank.account.dto.AccountDepositRequest;
import rs.ac.uns.sep.team15.bank.account.dto.AccountDepositResponse;
import rs.ac.uns.sep.team15.bank.account.dto.OpenPersonalAccountRequest;
import rs.ac.uns.sep.team15.bank.account.dto.OpenedPersonalAccountResponse;
import rs.ac.uns.sep.team15.bank.account.service.AccountOpeningService;
import rs.ac.uns.sep.team15.bank.account.service.EmployeeAccountDepositService;
import rs.ac.uns.sep.team15.bank.account.service.EmployeeAccountService;
import rs.ac.uns.sep.team15.bank.card.dto.IssueCardRequest;
import rs.ac.uns.sep.team15.bank.card.dto.IssuedCardResponse;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;

@RestController
@RequestMapping("/api/employee")
public class EmployeeAccountController {

    private final AccountOpeningService accountOpening;
    private final EmployeeAccountService employeeAccounts;
    private final EmployeeAccountDepositService accountDeposits;

    public EmployeeAccountController(AccountOpeningService accountOpening, EmployeeAccountService employeeAccounts,
                                     EmployeeAccountDepositService accountDeposits) {
        this.accountOpening = accountOpening;
        this.employeeAccounts = employeeAccounts;
        this.accountDeposits = accountDeposits;
    }

    @PostMapping("/customers")
    public ResponseEntity<OpenedPersonalAccountResponse> openPersonalAccount(
            @AuthenticationPrincipal EmployeePrincipal employee,
            @Valid @RequestBody OpenPersonalAccountRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(accountOpening.open(employee, request));
    }

    @PostMapping("/accounts/{accountId}/cards")
    public ResponseEntity<IssuedCardResponse> issueCard(
            @AuthenticationPrincipal EmployeePrincipal employee,
            @PathVariable UUID accountId,
            @RequestHeader("Idempotency-Key") UUID issuanceRequestId,
            @Valid @RequestBody IssueCardRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(employeeAccounts.issueCard(employee, accountId, issuanceRequestId, request));
    }

    @PostMapping("/accounts/{accountId}/deposits")
    public ResponseEntity<AccountDepositResponse> deposit(
            @AuthenticationPrincipal EmployeePrincipal employee,
            @PathVariable UUID accountId,
            @RequestHeader(value = "X-Step-Up-Code", required = false) String stepUpCode,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody AccountDepositRequest request) {
        EmployeeAccountDepositService.DepositResult result = accountDeposits.deposit(
                employee, stepUpCode, accountId, idempotencyKey, request);
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(result.deposit());
    }
}