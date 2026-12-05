package rs.ac.uns.sep.team15.bank.card.validation;

public final class LuhnUtil {

    private LuhnUtil() {
    }

    public static int checkDigit(String payload) {
        if (payload == null || !payload.matches("\\d+")) {
            throw new IllegalArgumentException("Payload must contain digits only");
        }
        return (10 - sum(payload, true) % 10) % 10;
    }

    public static boolean isValid(String number) {
        if (number == null || !number.matches("\\d{2,}")) {
            return false;
        }
        return sum(number, false) % 10 == 0;
    }

    private static int sum(String digits, boolean doubleRightmost) {
        int sum = 0;
        boolean doubleIt = doubleRightmost;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int digit = digits.charAt(i) - '0';
            if (doubleIt) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            doubleIt = !doubleIt;
        }
        return sum;
    }
}