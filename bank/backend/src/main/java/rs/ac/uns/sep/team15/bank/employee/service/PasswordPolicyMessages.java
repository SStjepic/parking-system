package rs.ac.uns.sep.team15.bank.employee.service;

import java.util.List;
import java.util.stream.Collectors;

public final class PasswordPolicyMessages {

    private PasswordPolicyMessages() {
    }

    public static String describe(List<String> codes) {
        return codes.stream().map(PasswordPolicyMessages::text).collect(Collectors.joining("; "));
    }

    private static String text(String code) {
        return switch (code) {
            case "TOO_SHORT" -> "must have at least " + PasswordPolicy.MIN_LENGTH + " characters";
            case "TOO_LONG" -> "must have at most " + PasswordPolicy.MAX_BYTES + " bytes";
            case "NO_LETTER" -> "must contain a letter";
            case "NO_DIGIT" -> "must contain a digit";
            case "CONTAINS_EMAIL" -> "must not contain the e-mail address";
            case "REUSE" -> "must differ from the current password";
            default -> "is not acceptable";
        };
    }
}