package rs.ac.uns.sep.team15.bank.customer.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;

@Component
public class CustomerTokenService {

    public static final String DEV_SECRET = "ZGV2LW9ubHktY3VzdG9tZXItand0LXNpZ25pbmcta2V5LTMyeA==";

    private static final String CLAIM_PHASE = "phase";
    private static final String CLAIM_PASSWORD_MARKER = "pca";
    private static final String CLAIM_TOKEN_TYPE = "token_type";
    private static final int MIN_KEY_BYTES = 32;

    private final String issuer;
    private final Duration phaseLifetime;
    private final Duration sessionLifetime;
    private final Clock clock;
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;

    public CustomerTokenService(@Value("${app.customer.jwt.secret}") String secret,
                                @Value("${app.jwt.secret}") String employeeSecret,
                                @Value("${app.customer.jwt.issuer}") String issuer,
                                @Value("${app.customer.phase-token-minutes}") long phaseMinutes,
                                @Value("${app.customer.session-minutes}") long sessionMinutes,
                                Clock clock, Environment environment) {
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalStateException("app.customer.jwt.issuer must be set");
        }
        if (phaseMinutes < 1 || sessionMinutes < 1) {
            throw new IllegalStateException("Customer token lifetimes must be positive");
        }
        byte[] keyBytes = decodeSecret(secret, "app.customer.jwt.secret");
        byte[] employeeKeyBytes = decodeSecret(employeeSecret, "app.jwt.secret");
        if (java.security.MessageDigest.isEqual(keyBytes, employeeKeyBytes)) {
            throw new IllegalStateException("Customer and employee JWT signing keys must be different");
        }
        if (DEV_SECRET.equals(secret.trim()) && !environment.acceptsProfiles(Profiles.of("dev", "test"))) {
            throw new IllegalStateException(
                    "The development customer JWT secret must not be used outside the 'dev' and 'test' profiles");
        }
        this.issuer = issuer;
        this.phaseLifetime = Duration.ofMinutes(phaseMinutes);
        this.sessionLifetime = Duration.ofMinutes(sessionMinutes);
        this.clock = clock;

        SecretKey key = new SecretKeySpec(keyBytes, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        NimbusJwtDecoder nimbus = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        nimbus.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        this.decoder = nimbus;
    }

    public IssuedCustomerToken issue(BankCustomer customer, CustomerTokenPhase phase) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant expires = now.plus(phase == CustomerTokenPhase.FULL ? sessionLifetime : phaseLifetime);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(customer.getId().toString())
                .issuedAt(now)
                .expiresAt(expires)
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_PHASE, phase.name())
                .claim(CLAIM_PASSWORD_MARKER, passwordMarker(customer))
                .claim(CLAIM_TOKEN_TYPE, "CUSTOMER")
                .build();
        String token = encoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new IssuedCustomerToken(token, expires, phase);
    }

    public Optional<ParsedCustomerToken> parse(String token) {
        if (token == null || token.isBlank() || token.length() > 4096) {
            return Optional.empty();
        }
        try {
            Jwt jwt = decoder.decode(token);
            if (!"CUSTOMER".equals(jwt.getClaimAsString(CLAIM_TOKEN_TYPE))) {
                return Optional.empty();
            }
            UUID id = UUID.fromString(jwt.getSubject());
            CustomerTokenPhase phase = CustomerTokenPhase.valueOf(jwt.getClaimAsString(CLAIM_PHASE));
            Object marker = jwt.getClaim(CLAIM_PASSWORD_MARKER);
            if (!(marker instanceof Number number)) {
                return Optional.empty();
            }
            return Optional.of(new ParsedCustomerToken(id, phase, number.longValue()));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    public static long passwordMarker(BankCustomer customer) {
        return customer.getPasswordChangedAt() == null ? 0L : customer.getPasswordChangedAt().toEpochMilli();
    }

    private static byte[] decodeSecret(String secret, String propertyName) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("Missing JWT signing key: " + propertyName);
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(secret.trim());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(propertyName + " is not valid Base64");
        }
        if (bytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException(propertyName + " must be at least 32 bytes");
        }
        return bytes;
    }
}