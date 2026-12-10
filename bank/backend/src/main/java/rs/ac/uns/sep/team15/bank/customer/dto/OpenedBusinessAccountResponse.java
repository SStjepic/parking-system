package rs.ac.uns.sep.team15.bank.customer.dto;

import rs.ac.uns.sep.team15.bank.account.dto.OpenedAccountView;

public record OpenedBusinessAccountResponse(OpenedBusinessCustomerView customer, OpenedAccountView account) {
}