package rs.ac.uns.sep.team15.psp.merchant;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.psp.audit.AuditAction;
import rs.ac.uns.sep.team15.psp.audit.AuditService;
import rs.ac.uns.sep.team15.psp.email.MerchantEmailOutbox;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

@Service
@RequiredArgsConstructor
public class MerchantService {

    static final Duration TEMP_PASSWORD_VALIDITY = Duration.ofHours(72);

    private final MerchantRepository merchantRepository;
    private final PspUserRepository userRepository;
    private final MerchantEmailOutbox emailOutbox;
    private final TempPasswordGenerator tempPasswordGenerator;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;
    private final Clock clock;

    @Transactional
    public MerchantResponse createMerchant(String name, String email, UUID adminId, String adminEmail,
                                           String ipAddress, String taxId) {
        String normalizedEmail = PspUser.normalizeEmail(email);
        String cleanName = name.trim();

        if (merchantRepository.existsByContactEmail(normalizedEmail)
                || userRepository.existsByEmail(normalizedEmail)) {
            throw new MerchantAlreadyExistsException(normalizedEmail);
        }

        Instant now = clock.instant();
        Instant tempPasswordExpiresAt = now.plus(TEMP_PASSWORD_VALIDITY);
        Merchant merchant = merchantRepository.save(
                new Merchant(cleanName, normalizedEmail, adminId, now,taxId));

        String tempPassword = tempPasswordGenerator.generate();
        userRepository.save(PspUser.newMerchantUser(normalizedEmail, passwordEncoder.encode(tempPassword),
                merchant.getId(), now, tempPasswordExpiresAt));
        emailOutbox.enqueueAccountCreated(merchant, tempPassword, tempPasswordExpiresAt, now);
        audit.record(AuditAction.MERCHANT_CREATED, adminId, adminEmail, ipAddress, merchant.getId());

        return MerchantResponse.from(merchant);
    }
}