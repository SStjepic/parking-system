package rs.ac.uns.sep.team15.bank.account.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Currency;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.account.dto.AccountDepositRequest;
import rs.ac.uns.sep.team15.bank.account.dto.AccountDepositResponse;
import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.model.AccountDeposit;
import rs.ac.uns.sep.team15.bank.account.repository.AccountDepositRepository;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.service.EmployeeStepUpService;

@Service
public class EmployeeAccountDepositService {

    private final AccountRepository accounts;
    private final AccountDepositRepository deposits;
    private final EmployeeStepUpService stepUp;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    public EmployeeAccountDepositService(AccountRepository accounts, AccountDepositRepository deposits,
                                         EmployeeStepUpService stepUp, AuditService audit, Clock clock,
                                         PlatformTransactionManager transactionManager) {
        this.accounts = accounts;
        this.deposits = deposits;
        this.stepUp = stepUp;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public DepositResult deposit(EmployeePrincipal employee, String code, UUID accountId, UUID idempotencyKey,
                                 AccountDepositRequest request) {
        String description = request.description().trim();
        AccountDeposit existing = deposits.findByIdempotencyKey(idempotencyKey).orElse(null);
        if (existing != null) {
            return replay(existing, employee, accountId, request, description);
        }

        stepUp.requireFreshEmployeeCode(employee, code);
        try {
            return tx.execute(status -> {
                AccountDeposit concurrent = deposits.findByIdempotencyKey(idempotencyKey).orElse(null);
                if (concurrent != null) {
                    return replay(concurrent, employee, accountId, request, description);
                }

                Account account = accounts.findByIdForUpdate(accountId)
                        .orElseThrow(() -> new NotFoundException("Account not found"));
                validateDeposit(account, request);

                BigDecimal balanceBefore = account.getBalance();
                BigDecimal balanceAfter = balanceBefore.add(request.amount());
                if (balanceAfter.precision() - Math.max(balanceAfter.scale(), 0) > 15) {
                    throw new BadRequestException("Deposit would exceed the account balance limit");
                }
                account.setBalance(balanceAfter);

                AccountDeposit deposit = deposits.saveAndFlush(new AccountDeposit(account, employee.id(),
                        idempotencyKey, request.amount(), request.currency(), description, balanceBefore, balanceAfter,
                        clock.instant()));
                audit.record(AuditActor.employee(employee.id().toString()), AuditAction.ACCOUNT_DEPOSIT_POSTED,
                        deposit.getId().toString());
                return new DepositResult(AccountDepositResponse.from(deposit), false);
            });
        } catch (DataIntegrityViolationException exception) {
            AccountDeposit concurrent = deposits.findByIdempotencyKey(idempotencyKey).orElse(null);
            if (concurrent != null) {
                return replay(concurrent, employee, accountId, request, description);
            }
            throw exception;
        }
    }

    private static void validateDeposit(Account account, AccountDepositRequest request) {
        if (request.amount() == null || request.amount().signum() <= 0) {
            throw new BadRequestException("Deposit amount must be positive");
        }
        if (!account.getCurrency().equals(request.currency())) {
            throw new BadRequestException("Deposit currency must match the account currency");
        }
        int fractionDigits;
        try {
            fractionDigits = Currency.getInstance(account.getCurrency()).getDefaultFractionDigits();
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("Account has an unsupported currency");
        }
        if (fractionDigits < 0 || request.amount().stripTrailingZeros().scale() > fractionDigits) {
            throw new BadRequestException("Deposit amount has too many decimal places for the currency");
        }
        if (request.description().isBlank() || request.description().length() > 250) {
            throw new BadRequestException("A deposit description of at most 250 characters is required");
        }
    }

    private static DepositResult replay(AccountDeposit existing, EmployeePrincipal employee, UUID accountId,
                                        AccountDepositRequest request, String description) {
        boolean sameRequest = existing.getEmployeeId().equals(employee.id())
                && existing.getAccount().getId().equals(accountId)
                && existing.getAmount().compareTo(request.amount()) == 0
                && existing.getCurrency().equals(request.currency())
                && existing.getDescription().equals(description);
        if (!sameRequest) {
            throw new ConflictException("This idempotency key was already used for a different deposit");
        }
        return new DepositResult(AccountDepositResponse.from(existing), true);
    }

    public record DepositResult(AccountDepositResponse deposit, boolean replayed) {
    }
}