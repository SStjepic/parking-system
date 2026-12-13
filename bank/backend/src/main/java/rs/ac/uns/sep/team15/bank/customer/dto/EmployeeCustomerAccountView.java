package rs.ac.uns.sep.team15.bank.customer.dto;

import java.math.BigDecimal;
import java.util.UUID;

import rs.ac.uns.sep.team15.bank.account.model.Account;

public record EmployeeCustomerAccountView(
        UUID id,
        String accountNumber,
        String currency,
        String balance,
        String availableBalance) {

    public static EmployeeCustomerAccountView from(Account account) {
        BigDecimal balance = account.getBalance();
        BigDecimal availableBalance = account.getAvailableBalance();
        return new EmployeeCustomerAccountView(account.getId(), account.getAccountNumber(), account.getCurrency(),
                balance.toPlainString(), availableBalance.toPlainString());
    }
}