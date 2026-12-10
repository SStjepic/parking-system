package rs.ac.uns.sep.team15.bank.customer.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.sep.team15.bank.account.model.Account;
import rs.ac.uns.sep.team15.bank.account.repository.AccountRepository;
import rs.ac.uns.sep.team15.bank.card.repository.CardRepository;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerAccountView;
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerCardView;
import rs.ac.uns.sep.team15.bank.customer.dto.CustomerProfile;
import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;
import rs.ac.uns.sep.team15.bank.customer.repository.BankCustomerRepository;
import rs.ac.uns.sep.team15.bank.customer.security.CustomerPrincipal;

@Service
public class CustomerSelfService {

    private final BankCustomerRepository customers;
    private final AccountRepository accounts;
    private final CardRepository cards;

    public CustomerSelfService(BankCustomerRepository customers, AccountRepository accounts, CardRepository cards) {
        this.customers = customers;
        this.accounts = accounts;
        this.cards = cards;
    }

    @Transactional(readOnly = true)
    public CustomerProfile profile(CustomerPrincipal principal) {
        return CustomerProfile.from(customer(principal.id()));
    }

    @Transactional(readOnly = true)
    public List<CustomerAccountView> accounts(CustomerPrincipal principal) {
        return accounts.findByCustomerId(principal.id()).stream().map(CustomerAccountView::from).toList();
    }

    @Transactional(readOnly = true)
    public List<CustomerCardView> cards(CustomerPrincipal principal, UUID accountId) {
        Account account = accounts.findByIdAndCustomerId(accountId, principal.id())
                .orElseThrow(NotFoundException::new);
        return cards.findByAccountId(account.getId()).stream().map(CustomerCardView::from).toList();
    }

    private BankCustomer customer(UUID id) {
        return customers.findById(id)
                .filter(BankCustomer::isActive)
                .orElseThrow(NotFoundException::new);
    }
}