package rs.ac.uns.sep.team15.bank.audit.service;

import rs.ac.uns.sep.team15.bank.crypto.service.PanMasker;

public final class AuditSanitizer {
    static final int ACTOR_MAX = 128;
    static final int RESOURCE_MAX = 128;
    static final int IP_MAX = 45;

    private AuditSanitizer() {
    }

    public static String actor(String value) {
        String cleaned = clean(value, ACTOR_MAX);
        return cleaned == null || cleaned.isBlank() ? "unknown" : cleaned;
    }

    public static String resource(String value) {
        String cleaned = clean(value, RESOURCE_MAX);
        if (cleaned == null || cleaned.isBlank()) {
            return null;
        }
        return cleaned.matches("\\d{13,19}") ? PanMasker.mask(cleaned) : cleaned;
    }

    public static String ip(String value) {
        String cleaned = clean(value, IP_MAX);
        return cleaned == null || cleaned.isBlank() ? null : cleaned;
    }

    static String clean(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String cleaned = value.replaceAll("\\p{Cntrl}", "_").trim();
        return cleaned.length() > maxLength ? cleaned.substring(0, maxLength) : cleaned;
    }
}