package rs.ac.uns.sep.team15.bank.account.dto;

import java.time.Instant;
import java.util.UUID;

import rs.ac.uns.sep.team15.bank.account.model.AccountDeposit;

public record AccountDepositResponse(
        UUID depositId,
        UUID accountId,
        String amount,
        String currency,
        String balanceBefore,
        String balanceAfter,
        Instant createdAt) {

    public static AccountDepositResponse from(AccountDeposit deposit) {
        return new AccountDepositResponse(deposit.getId(), deposit.getAccount().getId(),
                deposit.getAmount().toPlainString(), deposit.getCurrency(), deposit.getBalanceBefore().toPlainString(),
                deposit.getBalanceAfter().toPlainString(), deposit.getCreatedAt());
    }
}