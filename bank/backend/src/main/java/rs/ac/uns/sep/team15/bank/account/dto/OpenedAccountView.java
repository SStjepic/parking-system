package rs.ac.uns.sep.team15.bank.account.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record OpenedAccountView(UUID id, String accountNumber, String currency, BigDecimal balance) {
}