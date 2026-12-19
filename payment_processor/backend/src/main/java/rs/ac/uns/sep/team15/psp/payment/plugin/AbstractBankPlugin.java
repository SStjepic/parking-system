package rs.ac.uns.sep.team15.psp.payment.plugin;


import rs.ac.uns.sep.team15.psp.payment.exception.InvalidPaymentConfigException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public abstract class AbstractBankPlugin implements PaymentMethodPlugin {

    private static final Pattern ACCOUNT = Pattern.compile("^(\\d{3})-(\\d{1,13})-(\\d{2})$");

    protected Map<String, String> validateFields(Map<String, String> raw) {
        Map<String, String> errors = new LinkedHashMap<>();
        Map<String, String> clean = new LinkedHashMap<>();
        Map<String, String> input = raw == null ? Map.of() : raw;

        Set<String> allowed = fields().stream().map(ConfigField::name).collect(Collectors.toSet());
        input.keySet().stream().filter(k -> !allowed.contains(k))
                .forEach(k -> errors.put(k, "Nepoznato polje"));

        for (ConfigField f : fields()) {
            String value = input.get(f.name()) == null ? "" : input.get(f.name()).trim();
            if (value.isEmpty()) {
                if (f.required()) errors.put(f.name(), "Polje je obavezno");
            } else if (value.length() > f.maxLength()) {
                errors.put(f.name(), "Najviše " + f.maxLength() + " karaktera");
            } else {
                clean.put(f.name(), value);
            }
        }

        String account = clean.get("accountNumber");
        if (account != null && !errors.containsKey("accountNumber")) {
            Matcher m = ACCOUNT.matcher(account.replaceAll("\\s", ""));
            if (!m.matches()) {
                errors.put("accountNumber", "Format računa: 160-0000000012345-12");
            } else {
                clean.put("accountNumber",
                        m.group(1) + "-" + "0".repeat(13 - m.group(2).length()) + m.group(2) + "-" + m.group(3));
            }
        }

        if (!errors.isEmpty()) throw new InvalidPaymentConfigException(errors);
        return clean;
    }
}