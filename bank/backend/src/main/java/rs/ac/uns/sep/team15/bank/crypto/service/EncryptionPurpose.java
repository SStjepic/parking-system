package rs.ac.uns.sep.team15.bank.crypto.service;

public enum EncryptionPurpose {
    CARD_PAN,
    MERCHANT_HMAC_KEY,
    EMPLOYEE_TOTP_SECRET,
    CUSTOMER_TOTP_SECRET,
    CUSTOMER_JMBG,
    CUSTOMER_DOCUMENT_NUMBER,
    EMPLOYEE_JMBG,
    EMPLOYEE_DOCUMENT_NUMBER
}
