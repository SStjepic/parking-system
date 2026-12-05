package rs.ac.uns.sep.team15.bank.auth.filter;

import java.io.IOException;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import rs.ac.uns.sep.team15.bank.audit.model.AuditAction;
import rs.ac.uns.sep.team15.bank.audit.service.AuditActor;
import rs.ac.uns.sep.team15.bank.audit.service.AuditService;
import rs.ac.uns.sep.team15.bank.auth.model.PspPrincipal;
import rs.ac.uns.sep.team15.bank.auth.signature.PspSignature;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionPurpose;
import rs.ac.uns.sep.team15.bank.crypto.service.EncryptionService;
import rs.ac.uns.sep.team15.bank.merchant.model.Merchant;
import rs.ac.uns.sep.team15.bank.merchant.repository.MerchantRepository;

/**
 * Authenticates the PSP on /api/bank/payments/**: HMAC signature, merchant ID and a time window.
 * Every failure produces the same 401 response. An inactive PSP gets 403, but only after a valid signature.
 */
public class PspAuthenticationFilter extends OncePerRequestFilter {

    static final String HEADER_MERCHANT = "X-Merchant-Id";
    static final String HEADER_TIMESTAMP = "X-Timestamp";
    static final String HEADER_SIGNATURE = "X-Signature";

    private static final String PROTECTED_PATH = "/api/bank/payments";
    private static final byte[] DUMMY_KEY = new byte[32];
    private static final Logger log = LoggerFactory.getLogger(PspAuthenticationFilter.class);

    private final MerchantRepository merchants;
    private final EncryptionService encryption;
    private final AuditService audit;
    private final Clock clock;
    private final long toleranceSeconds;
    private final int maxBodyBytes;

    public PspAuthenticationFilter(MerchantRepository merchants, EncryptionService encryption,
                                   AuditService audit, Clock clock, long toleranceSeconds, int maxBodyBytes) {
        this.merchants = merchants;
        this.encryption = encryption;
        this.audit = audit;
        this.clock = clock;
        this.toleranceSeconds = toleranceSeconds;
        this.maxBodyBytes = maxBodyBytes;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !(path.equals(PROTECTED_PATH) || path.startsWith(PROTECTED_PATH + "/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        byte[] body = request.getInputStream().readNBytes(maxBodyBytes + 1);
        if (body.length > maxBodyBytes) {
            JsonErrorWriter.write(response, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "Payload too large");
            return;
        }

        String merchantId = request.getHeader(HEADER_MERCHANT);
        Optional<Merchant> authenticated = authenticate(merchantId, request.getHeader(HEADER_TIMESTAMP),
                request.getHeader(HEADER_SIGNATURE), request.getMethod(), target(request), body);

        if (authenticated.isEmpty()) {
            audit.record(AuditActor.anonymous(), AuditAction.AUTH_FAILED, merchantId);
            JsonErrorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }

        Merchant merchant = authenticated.get();
        if (!merchant.isActive()) {
            audit.record(AuditActor.merchant(merchant.getPspMerchantId()), AuditAction.AUTH_FAILED,
                    merchant.getPspMerchantId());
            JsonErrorWriter.write(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return;
        }

        PspPrincipal principal = new PspPrincipal(merchant.getId(), merchant.getPspMerchantId());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_PSP"))));
        chain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private Optional<Merchant> authenticate(String merchantId, String timestamp, String signature,
                                            String method, String target, byte[] body) {
        boolean timestampOk = false;
        if (timestamp != null && timestamp.matches("\\d{1,12}")) {
            long seconds = Long.parseLong(timestamp);
            timestampOk = Math.abs(clock.instant().getEpochSecond() - seconds) <= toleranceSeconds;
        }

        Optional<Merchant> merchant = merchantId == null || merchantId.isBlank()
                ? Optional.empty()
                : merchants.findByPspMerchantId(merchantId.trim());
        Optional<byte[]> key = merchant.flatMap(this::keyOf);

        boolean signatureOk = PspSignature.verify(key.orElse(DUMMY_KEY), timestamp == null ? "" : timestamp,
                method, target, body, signature);

        return merchant.isPresent() && key.isPresent() && timestampOk && signatureOk ? merchant : Optional.empty();
    }

    private Optional<byte[]> keyOf(Merchant merchant) {
        try {
            String encoded = encryption.decrypt(EncryptionPurpose.MERCHANT_HMAC_KEY,
                    merchant.getPspMerchantId(), merchant.getHmacKeyCiphertext());
            return Optional.of(Base64.getDecoder().decode(encoded));
        } catch (RuntimeException e) {
            log.error("Stored key of merchant {} cannot be read", merchant.getId());
            return Optional.empty();
        }
    }

    private static String target(HttpServletRequest request) {
        String query = request.getQueryString();
        return query == null ? request.getRequestURI() : request.getRequestURI() + "?" + query;
    }
}