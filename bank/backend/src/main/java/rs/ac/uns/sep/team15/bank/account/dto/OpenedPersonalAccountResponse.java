package rs.ac.uns.sep.team15.bank.account.dto;

public record OpenedPersonalAccountResponse(
        OpenedCustomerView customer,
        OpenedAccountView account,
        String temporaryPassword) {

    @Override
    public String toString() {
        return "OpenedPersonalAccountResponse[customer=" + customer + ", account=" + account
                + ", temporaryPassword=redacted]";
    }
}