package rs.ac.uns.sep.team15.bank.ips.validation;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.issuing.generator.AccountNumberGenerator;

public final class IpsPayload {
    private static final Set<String> TAGS = Set.of("K", "V", "C", "R", "N", "I", "P", "SF", "S", "RO", "RL");
    private static final Pattern TEXT = Pattern.compile("[A-Za-zČĆŽŠĐčćžšđ0-9 \\n!\"#$%&'()*+,./:;<=>?@\\[\\]\\^_`{}~‘’“”„-]+");

    private IpsPayload() { }

    public static Map<String, String> validate(String payload) {
        if (payload == null || payload.isEmpty() || !payload.equals(payload.strip())
                || payload.getBytes(StandardCharsets.UTF_8).length > 331
                || !payload.startsWith("K:PR|V:01|C:1|")) throw invalid();
        Map<String, String> fields = new LinkedHashMap<>();
        for (String part : payload.split("\\|", -1)) {
            int colon = part.indexOf(':');
            if (colon < 1 || colon == part.length() - 1) throw invalid();
            String tag = part.substring(0, colon);
            if (!TAGS.contains(tag) || fields.putIfAbsent(tag, part.substring(colon + 1)) != null) throw invalid();
        }
        if (!AccountNumberGenerator.isValid(fields.get("R"))) throw invalid();
        text(fields.get("N"), 70, true);
        String amount = fields.get("I");
        if (amount == null || amount.length() > 18 || !amount.matches("RSD[0-9]+,[0-9]{0,2}")
                || new BigDecimal(amount.substring(3).replace(',', '.')).signum() <= 0
                || new BigDecimal(amount.substring(3).replace(',', '.')).compareTo(new BigDecimal("999999999999.99")) > 0) throw invalid();
        if (fields.get("SF") == null || !fields.get("SF").matches("[12][0-9]{2}")) throw invalid();
        if (fields.containsKey("P")) text(fields.get("P"), 70, true);
        if (fields.containsKey("S")) text(fields.get("S"), 35, false);
        if (fields.containsKey("RO") && fields.containsKey("RL")) throw invalid();
        if (fields.containsKey("RO")) {
            String reference = fields.get("RO");
            if (reference.length() > 25 || !reference.matches("[0-9]{2}[A-Za-z0-9-]+")) throw invalid();
            if (reference.startsWith("97") && (!reference.substring(2).matches("[0-9]{2}[A-Z0-9]+")
                    || mod97(expandReference(reference.substring(4)) + reference.substring(2, 4)) != 1)) throw invalid();
        }
        if (fields.containsKey("RL")) {
            String reference = fields.get("RL");
            if (reference.length() > 140 || !reference.matches("[A-Za-z0-9]+")) throw invalid();
        }
        return Map.copyOf(fields);
    }

    public static String generate(String account, String name, BigDecimal amount, String reference) {
        String payload = "K:PR|V:01|C:1|R:" + account + "|N:" + name.strip()
                + "|I:RSD" + amount.setScale(2).toPlainString().replace('.', ',')
                + "|SF:221|S:Parking payment|RO:" + reference;
        validate(payload);
        return payload;
    }

    private static void text(String value, int max, boolean multiline) {
        if (value == null || value.isBlank() || value.length() > max || !TEXT.matcher(value).matches()
                || value.split("\\n", -1).length > (multiline ? 3 : 1)) throw invalid();
    }

    private static String expandReference(String reference) {
        StringBuilder digits = new StringBuilder();
        for (char character : reference.toCharArray()) {
            if (character >= 'A' && character <= 'Z') digits.append(character - 'A' + 10);
            else digits.append(character);
        }
        return digits.toString();
    }

    private static int mod97(String digits) {
        int remainder = 0;
        for (int i = 0; i < digits.length(); i++) remainder = (remainder * 10 + digits.charAt(i) - '0') % 97;
        return remainder;
    }

    private static BadRequestException invalid() { return new BadRequestException("Invalid or unsupported NBS IPS QR code"); }
}
