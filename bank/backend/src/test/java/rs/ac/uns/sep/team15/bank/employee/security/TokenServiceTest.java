package rs.ac.uns.sep.team15.bank.employee.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.mock.env.MockEnvironment;

import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;

class TokenServiceTest {

    private static final String SECRET_A = key("a");
    private static final String SECRET_B = key("b");

    private static String key(String letter) {
        return Base64.getEncoder().encodeToString(letter.repeat(32).getBytes(StandardCharsets.UTF_8));
    }

    private static Environment environment(String profile) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profile);
        return environment;
    }

    private static TokenService service(String secret, String issuer, Clock clock) {
        return new TokenService(secret, issuer, 10, 30, clock, environment("test"));
    }

    private static TokenService service(String secret) {
        return service(secret, "bank", Clock.systemUTC());
    }

    private static BankEmployee employee() {
        BankEmployee employee = new BankEmployee();
        employee.setId(UUID.randomUUID());
        employee.setEmail("someone@bank.example");
        employee.setRole(EmployeeRole.EMPLOYEE);
        employee.setPasswordChangedAt(Instant.now());
        return employee;
    }

    @Test
    void aTokenCarriesTheEmployeeThePhaseAndThePasswordMarker() {
        TokenService tokens = service(SECRET_A);
        BankEmployee employee = employee();

        ParsedToken parsed = tokens.parse(tokens.issue(employee, TokenPhase.MFA_SETUP).token()).orElseThrow();

        assertEquals(employee.getId(), parsed.employeeId());
        assertEquals(TokenPhase.MFA_SETUP, parsed.phase());
        assertEquals(TokenService.passwordMarker(employee), parsed.passwordMarker());
    }

    @Test
    void everyPhaseRoundTrips() {
        TokenService tokens = service(SECRET_A);
        for (TokenPhase phase : TokenPhase.values()) {
            assertEquals(phase, tokens.parse(tokens.issue(employee(), phase).token()).orElseThrow().phase());
        }
    }

    @Test
    void phaseTokensLiveShorterThanAFullSession() {
        TokenService tokens = service(SECRET_A);
        Instant now = Instant.now();
        Duration phase = Duration.between(now, tokens.issue(employee(), TokenPhase.PASSWORD_CHANGE).expiresAt());
        Duration full = Duration.between(now, tokens.issue(employee(), TokenPhase.FULL).expiresAt());

        assertTrue(phase.compareTo(Duration.ofSeconds(595)) > 0 && phase.compareTo(Duration.ofSeconds(605)) < 0, phase.toString());
        assertTrue(full.compareTo(Duration.ofSeconds(1795)) > 0 && full.compareTo(Duration.ofSeconds(1805)) < 0, full.toString());
    }

    @Test
    void everyTokenIsDifferent() {
        TokenService tokens = service(SECRET_A);
        BankEmployee employee = employee();
        assertFalse(tokens.issue(employee, TokenPhase.FULL).token().equals(tokens.issue(employee, TokenPhase.FULL).token()));
    }

    @Test
    void anExpiredTokenIsRefused() {
        Clock past = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);
        String token = service(SECRET_A, "bank", past).issue(employee(), TokenPhase.FULL).token();
        assertTrue(service(SECRET_A).parse(token).isEmpty());
    }

    @Test
    void aTokenSignedWithAnotherKeyIsRefused() {
        String token = service(SECRET_B).issue(employee(), TokenPhase.FULL).token();
        assertTrue(service(SECRET_A).parse(token).isEmpty());
    }

    @Test
    void aTokenOfAnotherIssuerIsRefused() {
        String token = service(SECRET_A, "someone-else", Clock.systemUTC()).issue(employee(), TokenPhase.FULL).token();
        assertTrue(service(SECRET_A).parse(token).isEmpty());
    }

    @Test
    void aChangedTokenIsRefused() {
        TokenService tokens = service(SECRET_A);
        String token = tokens.issue(employee(), TokenPhase.FULL).token();
        String[] parts = token.split("\\.");
        char last = parts[1].charAt(parts[1].length() - 1);
        String changed = parts[0] + "." + parts[1].substring(0, parts[1].length() - 1) + (last == 'A' ? 'B' : 'A')
                + "." + parts[2];
        assertTrue(tokens.parse(changed).isEmpty());
    }

    @Test
    void aTokenWithoutASignatureIsRefused() {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String header = encoder.encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        long exp = Instant.now().plusSeconds(600).getEpochSecond();
        String payload = encoder.encodeToString(("{\"iss\":\"bank\",\"sub\":\"" + UUID.randomUUID()
                + "\",\"exp\":" + exp + ",\"phase\":\"FULL\",\"pca\":0}").getBytes(StandardCharsets.UTF_8));
        assertTrue(service(SECRET_A).parse(header + "." + payload + ".").isEmpty());
    }

    @Test
    void nonsenseIsRefused() {
        TokenService tokens = service(SECRET_A);
        for (String value : new String[]{null, "", "   ", "abc", "a.b.c", "Bearer x", "x".repeat(5000)}) {
            assertTrue(tokens.parse(value).isEmpty(), String.valueOf(value));
        }
    }

    @Test
    void theSigningKeyIsChecked() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        assertThrows(IllegalStateException.class, () -> service(shortKey));
        assertThrows(IllegalStateException.class, () -> service(""));
        assertThrows(IllegalStateException.class, () -> service(null));
        assertThrows(IllegalStateException.class, () -> service("not base64!!"));
    }

    @Test
    void theDevelopmentKeyIsRefusedOutsideDevAndTest() {
        assertThrows(IllegalStateException.class, () ->
                new TokenService(TokenService.DEV_SECRET, "bank", 10, 30, Clock.systemUTC(), environment("prod")));
        new TokenService(TokenService.DEV_SECRET, "bank", 10, 30, Clock.systemUTC(), environment("dev"));
        new TokenService(SECRET_A, "bank", 10, 30, Clock.systemUTC(), environment("prod"));
    }

    @Test
    void theMarkerIsZeroUntilThePasswordIsChanged() {
        BankEmployee employee = new BankEmployee();
        assertEquals(0L, TokenService.passwordMarker(employee));
        employee.setPasswordChangedAt(Instant.ofEpochMilli(1_700_000_000_123L));
        assertEquals(1_700_000_000_123L, TokenService.passwordMarker(employee));
    }
}