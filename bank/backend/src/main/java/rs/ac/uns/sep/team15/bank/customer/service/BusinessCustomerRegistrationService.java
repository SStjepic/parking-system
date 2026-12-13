package rs.ac.uns.sep.team15.bank.customer.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.account.dto.OpenedAccountView;
import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.customer.dto.OpenBusinessAccountRequest;
import rs.ac.uns.sep.team15.bank.customer.dto.OpenedBusinessAccountResponse;
import rs.ac.uns.sep.team15.bank.customer.dto.OpenedBusinessCustomerView;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.validation.TaxIdValidator;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.issuing.generator.AccountNumberGenerator;

@Service
public class BusinessCustomerRegistrationService {

    private static final BigDecimal OPENING_BALANCE = BigDecimal.ZERO.setScale(4);

    private final BankCustomerRepository customers;
    private final AccountRepository accounts;
    private final AccountNumberGenerator accountNumbers;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    public BusinessCustomerRegistrationService(BankCustomerRepository customers, AccountRepository accounts,
                                               AccountNumberGenerator accountNumbers, AuditService audit,
                                               Clock clock, PlatformTransactionManager transactionManager) {
        this.customers = customers;
        this.accounts = accounts;
        this.accountNumbers = accountNumbers;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public OpenedBusinessAccountResponse open(EmployeePrincipal employee, OpenBusinessAccountRequest request) {
        String taxId = TaxIdValidator.normalize(request.taxId());
        if (!TaxIdValidator.isValid(taxId)) {
            throw new BadRequestException("Invalid business tax ID");
        }
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String businessName = request.businessName().trim();
        try {
            return tx.execute(status -> {
                if (customers.findByEmail(email).isPresent() || customers.findByTaxId(taxId).isPresent()) {
                    throw new ConflictException("A customer with this email or tax ID already exists");
                }

                BankCustomer customer = new BankCustomer();
                customer.setCustomerType(CustomerType.BUSINESS);
                customer.setFullName(businessName);
                customer.setEmail(email);
                customer.setTaxId(taxId);
                customer.setCreatedAt(clock.instant());
                BankCustomer savedCustomer = customers.saveAndFlush(customer);

                Account account = new Account();
                account.setCustomer(savedCustomer);
                account.setAccountNumber(accountNumbers.next());
                account.setCurrency("RSD");
                account.setBalance(OPENING_BALANCE);
                account.setReservedBalance(OPENING_BALANCE);
                Account savedAccount = accounts.saveAndFlush(account);

                String actor = AuditActor.employee(employee.id().toString());
                audit.record(actor, AuditAction.CUSTOMER_CREATED, savedCustomer.getId().toString());
                audit.record(actor, AuditAction.ACCOUNT_OPENED, savedAccount.getId().toString());
                return new OpenedBusinessAccountResponse(
                        new OpenedBusinessCustomerView(savedCustomer.getId(), savedCustomer.getFullName(),
                                savedCustomer.getEmail(), savedCustomer.getTaxId()),
                        new OpenedAccountView(savedAccount.getId(), savedAccount.getAccountNumber(),
                                savedAccount.getCurrency(), savedAccount.getBalance()));
            });
        } catch (DataIntegrityViolationException exception) {
            throw new ConflictException("A customer with this email or tax ID already exists");
        }
    }
}