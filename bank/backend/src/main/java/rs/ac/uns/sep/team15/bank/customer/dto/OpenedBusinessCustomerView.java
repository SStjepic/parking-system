package rs.ac.uns.sep.team15.bank.customer.dto;

import java.util.UUID;

public record OpenedBusinessCustomerView(UUID id, String businessName, String email, String taxId) {
}