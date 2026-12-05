package rs.ac.uns.sep.team15.bank.card.validation;

import java.time.YearMonth;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CardExpiry {

    public static final int MAX_YEARS_AHEAD = 10;

    private static final Pattern FORMAT = Pattern.compile("(0[1-9]|1[0-2])/(\\d{2})");

    private CardExpiry() {
    }

    public static Optional<YearMonth> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        Matcher matcher = FORMAT.matcher(value.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        int month = Integer.parseInt(matcher.group(1));
        int year = 2000 + Integer.parseInt(matcher.group(2));
        return Optional.of(YearMonth.of(year, month));
    }


    public static boolean isUsable(YearMonth expiry, YearMonth now) {
        return !expiry.isBefore(now) && !expiry.isAfter(now.plusYears(MAX_YEARS_AHEAD));
    }
}