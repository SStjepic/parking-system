package rs.ac.uns.sep.team15.bank.customer.dto;

import java.math.BigDecimal;
import java.util.UUID;

import rs.ac.uns.sep.team15.bank.account.model.Account;

public record CustomerAccountView(
        UUID id,
        String accountNumber,
        String currency,
        BigDecimal balance,
        BigDecimal availableBalance) {

    public static CustomerAccountView from(Account account) {
        return new CustomerAccountView(account.getId(), account.getAccountNumber(), account.getCurrency(),
                account.getBalance(), account.getAvailableBalance());
    }
}