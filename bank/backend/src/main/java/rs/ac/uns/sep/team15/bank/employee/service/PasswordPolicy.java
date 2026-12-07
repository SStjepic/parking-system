package rs.ac.uns.sep.team15.bank.employee.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;

@Component
public class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_BYTES = 72;
    private static final int MIN_NAME_PART = 4;

    public List<String> check(String password, String email) {
        List<String> problems = new ArrayList<>();
        if (password == null || password.isEmpty()) {
            problems.add("TOO_SHORT");
            return problems;
        }
        if (password.codePointCount(0, password.length()) < MIN_LENGTH) {
            problems.add("TOO_SHORT");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            problems.add("TOO_LONG");
        }
        if (password.codePoints().noneMatch(Character::isLetter)) {
            problems.add("NO_LETTER");
        }
        if (password.codePoints().noneMatch(Character::isDigit)) {
            problems.add("NO_DIGIT");
        }
        if (containsPartOfEmail(password, email)) {
            problems.add("CONTAINS_EMAIL");
        }
        return problems;
    }

    public boolean isValid(String password, String email) {
        return check(password, email).isEmpty();
    }

    private static boolean containsPartOfEmail(String password, String email) {
        if (email == null || email.isBlank()) {
            return false;
        }
        String lower = password.toLowerCase(Locale.ROOT);
        String address = email.trim().toLowerCase(Locale.ROOT);
        if (lower.contains(address)) {
            return true;
        }
        int at = address.indexOf('@');
        String localPart = at > 0 ? address.substring(0, at) : address;
        return localPart.length() >= MIN_NAME_PART && lower.contains(localPart);
    }
}