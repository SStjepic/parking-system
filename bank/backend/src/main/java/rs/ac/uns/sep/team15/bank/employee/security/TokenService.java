package rs.ac.uns.sep.team15.bank.employee.security;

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

import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;


@Component
public class TokenService {

    public static final String DEV_SECRET = "ZGV2LW9ubHktand0LXNpZ25pbmcta2V5LTMyYnl0ZXM=";

    private static final String CLAIM_PHASE = "phase";
    private static final String CLAIM_PASSWORD_MARKER = "pca";
    private static final int MIN_KEY_BYTES = 32;

    private final String issuer;
    private final Duration phaseLifetime;
    private final Duration sessionLifetime;
    private final Clock clock;
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;

    public TokenService(@Value("${app.jwt.secret}") String secret,
                        @Value("${app.jwt.issuer}") String issuer,
                        @Value("${app.employee.phase-token-minutes}") long phaseMinutes,
                        @Value("${app.employee.session-minutes}") long sessionMinutes,
                        Clock clock, Environment environment) {
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalStateException("app.jwt.issuer must be set");
        }
        if (phaseMinutes < 1 || sessionMinutes < 1) {
            throw new IllegalStateException("Token lifetimes must be positive");
        }
        byte[] keyBytes = decodeSecret(secret);
        if (DEV_SECRET.equals(secret.trim()) && !environment.acceptsProfiles(Profiles.of("dev", "test"))) {
            throw new IllegalStateException(
                    "The development JWT secret must not be used outside the 'dev' and 'test' profiles");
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

    public IssuedToken issue(BankEmployee employee, TokenPhase phase) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant expires = now.plus(phase == TokenPhase.FULL ? sessionLifetime : phaseLifetime);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(employee.getId().toString())
                .issuedAt(now)
                .expiresAt(expires)
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_PHASE, phase.name())
                .claim(CLAIM_PASSWORD_MARKER, passwordMarker(employee))
                .build();
        String token = encoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new IssuedToken(token, expires, phase);
    }

    public Optional<ParsedToken> parse(String token) {
        if (token == null || token.isBlank() || token.length() > 4096) {
            return Optional.empty();
        }
        try {
            Jwt jwt = decoder.decode(token);
            UUID id = UUID.fromString(jwt.getSubject());
            TokenPhase phase = TokenPhase.valueOf(jwt.getClaimAsString(CLAIM_PHASE));
            Object marker = jwt.getClaim(CLAIM_PASSWORD_MARKER);
            if (!(marker instanceof Number number)) {
                return Optional.empty();
            }
            return Optional.of(new ParsedToken(id, phase, number.longValue()));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    public static long passwordMarker(BankEmployee employee) {
        return employee.getPasswordChangedAt() == null ? 0L : employee.getPasswordChangedAt().toEpochMilli();
    }

    private static byte[] decodeSecret(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("Missing JWT signing key: app.jwt.secret");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(secret.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("app.jwt.secret is not valid Base64");
        }
        if (bytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException("app.jwt.secret must be at least 32 bytes");
        }
        return bytes;
    }
}