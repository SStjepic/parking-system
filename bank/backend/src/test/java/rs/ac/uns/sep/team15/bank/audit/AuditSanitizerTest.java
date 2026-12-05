package rs.ac.uns.sep.team15.bank.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.audit.service.AuditSanitizer;

class AuditSanitizerTest {

    @Test
    void missingActorBecomesUnknown() {
        assertEquals("unknown", AuditSanitizer.actor(null));
        assertEquals("unknown", AuditSanitizer.actor("   "));
    }

    @Test
    void controlCharactersAreReplaced() {
        assertEquals("a_b_c", AuditSanitizer.actor("a\nb\tc"));
        assertEquals("line1_line2", AuditSanitizer.resource("line1\r\nline2").replace("__", "_"));
    }

    @Test
    void longValuesAreTruncated() {
        assertEquals(128, AuditSanitizer.actor("a".repeat(500)).length());
        assertEquals(128, AuditSanitizer.resource("b".repeat(500)).length());
        assertEquals(45, AuditSanitizer.ip("1".repeat(100)).length());
    }

    @Test
    void cardLikeResourceIsMasked() {
        assertEquals("**** **** **** 1111", AuditSanitizer.resource("4111111111111111"));
    }

    @Test
    void ordinaryResourceIsUnchanged() {
        assertEquals("tx-123", AuditSanitizer.resource("tx-123"));
        assertEquals("1234567", AuditSanitizer.resource("1234567"));
    }

    @Test
    void emptyResourceAndIpBecomeNull() {
        assertNull(AuditSanitizer.resource(null));
        assertNull(AuditSanitizer.resource(" "));
        assertNull(AuditSanitizer.ip(null));
    }
}