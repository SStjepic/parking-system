package rs.ac.uns.sep.team15.bank.customer.validation;

public final class TaxIdValidator {

    private static final int REGISTRATION_LENGTH = 8;

    private TaxIdValidator() {
    }

    public static String normalize(String value) {
        return value == null ? "" : value.replaceAll("[ -]", "");
    }

    public static boolean isValid(String value) {
        if (value == null || !value.matches("[1-9]\\d{8}")) {
            return false;
        }
        return checkDigit(value.substring(0, REGISTRATION_LENGTH)) == value.charAt(REGISTRATION_LENGTH) - '0';
    }

    public static int checkDigit(String registrationNumber) {
        if (registrationNumber == null || !registrationNumber.matches("\\d{8}")) {
            throw new IllegalArgumentException("Registration number must have exactly 8 digits");
        }
        int product = 10;
        for (int i = 0; i < REGISTRATION_LENGTH; i++) {
            int sum = (registrationNumber.charAt(i) - '0' + product) % 10;
            if (sum == 0) {
                sum = 10;
            }
            product = (2 * sum) % 11;
        }
        return (11 - product) % 10;
    }
}