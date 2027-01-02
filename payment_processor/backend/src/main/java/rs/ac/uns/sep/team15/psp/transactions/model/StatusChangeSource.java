package rs.ac.uns.sep.team15.psp.transactions.model;

/** What caused a status change. Extended as new triggers (bank callback, expiry job) are added. */
public enum StatusChangeSource {
    MERCHANT_INIT,
    METHOD_SELECTED,
    BANK_INIT_REJECTED,
    BANK_STATUS_QUERY,
    BANK_CALLBACK,
    PAYPAL_PROVIDER_REJECTED,
    PAYPAL_BUYER_CANCELLED,
    PAYPAL_CAPTURED
}