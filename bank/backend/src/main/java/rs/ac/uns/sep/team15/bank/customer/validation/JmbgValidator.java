package rs.ac.uns.sep.team15.bank.customer.validation;

import java.time.LocalDate;

public final class JmbgValidator {

    private JmbgValidator() {
    }

    public static boolean isValid(String value) {
        if (value == null || !value.matches("\\d{13}")) {
            return false;
        }
        int[] digits = value.chars().map(character -> character - '0').toArray();
        int weightedSum = 7 * (digits[0] + digits[6])
                + 6 * (digits[1] + digits[7])
                + 5 * (digits[2] + digits[8])
                + 4 * (digits[3] + digits[9])
                + 3 * (digits[4] + digits[10])
                + 2 * (digits[5] + digits[11]);
        int checkDigit = 11 - weightedSum % 11;
        if (checkDigit > 9) {
            checkDigit = 0;
        }
        return digits[12] == checkDigit;
    }

    public static boolean matchesDateOfBirth(String value, LocalDate dateOfBirth) {
        return isValid(value)
                && dateOfBirth != null
                && Integer.parseInt(value.substring(0, 2)) == dateOfBirth.getDayOfMonth()
                && Integer.parseInt(value.substring(2, 4)) == dateOfBirth.getMonthValue()
                && Integer.parseInt(value.substring(4, 7)) == dateOfBirth.getYear() % 1000;
    }
}