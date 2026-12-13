package rs.ac.uns.sep.team15.bank.customer.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.customer.dto.EmployeeCustomerAccountView;
import rs.ac.uns.sep.team15.bank.customer.dto.EmployeeCustomerDirectoryItem;
import rs.ac.uns.sep.team15.bank.customer.dto.EmployeeCustomerDirectoryPage;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.model.CustomerType;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;

@Service
public class EmployeeCustomerDirectoryService {

    private final BankCustomerRepository customers;
    private final AccountRepository accounts;
    private final AuditService audit;

    public EmployeeCustomerDirectoryService(BankCustomerRepository customers, AccountRepository accounts,
                                            AuditService audit) {
        this.customers = customers;
        this.accounts = accounts;
        this.audit = audit;
    }

    @Transactional
    public EmployeeCustomerDirectoryPage list(EmployeePrincipal employee, String query, CustomerType type,
                                              int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("fullName").ascending().and(Sort.by("email")));
        String search = query == null ? "" : query.trim();
        Page<BankCustomer> result = customers.searchDirectory(search, type, pageable);
        List<UUID> customerIds = result.getContent().stream().map(BankCustomer::getId).toList();
        List<rs.ac.uns.sep.team15.bank.account.model.Account> customerAccounts = customerIds.isEmpty()
                ? List.of()
                : accounts.findByCustomerIdInOrderByAccountNumberAsc(customerIds);
        Map<UUID, List<EmployeeCustomerAccountView>> accountsByCustomer = customerAccounts.stream()
                .collect(Collectors.groupingBy(account -> account.getCustomer().getId(),
                        Collectors.mapping(EmployeeCustomerAccountView::from, Collectors.toList())));

        List<EmployeeCustomerDirectoryItem> items = result.getContent().stream()
                .map(customer -> view(customer, accountsByCustomer.getOrDefault(customer.getId(), List.of())))
                .toList();
        audit.record(AuditActor.employee(employee.id().toString()), AuditAction.CUSTOMER_DIRECTORY_VIEWED,
                "page:" + page + ":employee:" + employee.id());
        return new EmployeeCustomerDirectoryPage(items, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), result.hasNext());
    }

    private static EmployeeCustomerDirectoryItem view(BankCustomer customer,
                                                       List<EmployeeCustomerAccountView> accounts) {
        return new EmployeeCustomerDirectoryItem(customer.getId(), customer.getCustomerType().name(),
                customer.getFullName(), customer.getEmail(), customer.getCreatedAt(), accounts);
    }
}