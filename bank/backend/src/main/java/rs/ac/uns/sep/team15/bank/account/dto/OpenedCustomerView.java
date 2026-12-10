package rs.ac.uns.sep.team15.bank.account.dto;

import java.util.UUID;

public record OpenedCustomerView(UUID id, String fullName, String email) {
}