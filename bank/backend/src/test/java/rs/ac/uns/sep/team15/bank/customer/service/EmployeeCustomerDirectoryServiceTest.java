package rs.ac.uns.sep.team15.bank.customer.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.security.EmployeePrincipal;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;

class EmployeeCustomerDirectoryServiceTest {

    @Test
    void usesAnEmptyTextQueryWhenSearchIsNotProvided() {
        BankCustomerRepository customers = mock(BankCustomerRepository.class);
        AccountRepository accounts = mock(AccountRepository.class);
        AuditService audit = mock(AuditService.class);
        when(customers.searchDirectory(eq(""), isNull(), any(Pageable.class))).thenReturn(Page.empty());

        EmployeeCustomerDirectoryService directory = new EmployeeCustomerDirectoryService(customers, accounts, audit);
        EmployeePrincipal employee = new EmployeePrincipal(UUID.randomUUID(), "employee@bank.test",
                EmployeeRole.EMPLOYEE, TokenPhase.FULL);

        directory.list(employee, null, null, 0, 20);

        verify(customers).searchDirectory(eq(""), isNull(), any(Pageable.class));
    }
}