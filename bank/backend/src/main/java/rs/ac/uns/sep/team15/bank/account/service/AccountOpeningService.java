package rs.ac.uns.sep.team15.bank.account.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.sep.team15.bank.account.dto.OpenedAccountView;
import rs.ac.uns.sep.team15.bank.account.dto.OpenedCustomerView;
import rs.ac.uns.sep.team15.bank.account.dto.OpenedPersonalAccountResponse;
import rs.ac.uns.sep.team15.bank.account.dto.OpenPersonalAccountRequest;
import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.common.exception.ConflictException;
import rs.ac.uns.sep.team15.bank.crypto.service.CustomerPiiService;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.service.PasswordHasher;
import rs.ac.uns.sep.team15.bank.employee.service.PasswordPolicy;
import rs.ac.uns.sep.team15.bank.issuing.generator.AccountNumberGenerator;
import rs.ac.uns.sep.team15.bank.issuing.generator.TemporaryPasswordGenerator;

@Service
public class AccountOpeningService {

    private static final int PASSWORD_GENERATION_ATTEMPTS = 16;
    private static final BigDecimal OPENING_BALANCE = BigDecimal.ZERO.setScale(4);

    private final BankCustomerRepository customers;
    private final AccountRepository accounts;
    private final AccountNumberGenerator accountNumbers;
    private final TemporaryPasswordGenerator passwords;
    private final PasswordHasher hasher;
    private final PasswordPolicy passwordPolicy;
    private final CustomerPiiService customerPii;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    public AccountOpeningService(BankCustomerRepository customers, AccountRepository accounts,
                                 AccountNumberGenerator accountNumbers, TemporaryPasswordGenerator passwords,
                                 PasswordHasher hasher, PasswordPolicy passwordPolicy, CustomerPiiService customerPii,
                                 AuditService audit, Clock clock, PlatformTransactionManager transactionManager) {
        this.customers = customers;
        this.accounts = accounts;
        this.accountNumbers = accountNumbers;
        this.passwords = passwords;
        this.hasher = hasher;
        this.passwordPolicy = passwordPolicy;
        this.customerPii = customerPii;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public OpenedPersonalAccountResponse open(EmployeePrincipal employee, OpenPersonalAccountRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String firstName = request.firstName().trim();
        String lastName = request.lastName().trim();
        String jmbgHash = customerPii.hashJmbg(request.jmbg());
        String temporaryPassword = newTemporaryPassword(email);
        try {
            return tx.execute(status -> {
                if (customers.findByEmail(email).isPresent() || customers.findByJmbgHash(jmbgHash).isPresent()) {
                    throw new ConflictException("A customer with this email or JMBG already exists");
                }
                BankCustomer customer = new BankCustomer();
                customer.setCustomerType(CustomerType.INDIVIDUAL);
                customer.setFullName(firstName + " " + lastName);
                customer.setFirstName(firstName);
                customer.setLastName(lastName);
                customer.setEmail(email);
                customer.setJmbgHash(jmbgHash);
                customer.setDateOfBirth(request.dateOfBirth());
                customer.setNationality(request.nationality().trim());
                customer.setCountry(request.country().trim());
                customer.setCity(request.city().trim());
                customer.setStreet(request.street().trim());
                customer.setStreetNumber(request.streetNumber().trim());
                customer.setPostalCode(request.postalCode().trim());
                customer.setPhoneNumber(request.phoneNumber().trim());
                customer.setIdentificationDocumentType(request.identificationDocumentType());
                customer.setIdentificationDocumentExpiryDate(request.identificationDocumentExpiryDate());
                customer.setPasswordHash(hasher.hash(temporaryPassword));
                customer.setCreatedAt(clock.instant());
                BankCustomer savedCustomer = customers.save(customer);
                savedCustomer.setJmbgCiphertext(customerPii.encryptJmbg(savedCustomer.getId(), request.jmbg()));
                savedCustomer.setIdentificationDocumentNumberCiphertext(customerPii.encryptDocumentNumber(
                        savedCustomer.getId(), request.identificationDocumentNumber().trim()));
                savedCustomer = customers.saveAndFlush(savedCustomer);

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
                return new OpenedPersonalAccountResponse(
                        new OpenedCustomerView(savedCustomer.getId(), savedCustomer.getFullName(), savedCustomer.getEmail()),
                        new OpenedAccountView(savedAccount.getId(), savedAccount.getAccountNumber(),
                                savedAccount.getCurrency(), savedAccount.getBalance()),
                        temporaryPassword);
            });
        } catch (DataIntegrityViolationException exception) {
            throw new ConflictException("A customer with this email or JMBG already exists");
        }
    }

    private String newTemporaryPassword(String email) {
        for (int attempt = 0; attempt < PASSWORD_GENERATION_ATTEMPTS; attempt++) {
            String candidate = passwords.generate();
            if (passwordPolicy.isValid(candidate, email)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to generate a password that satisfies the password policy");
    }
}