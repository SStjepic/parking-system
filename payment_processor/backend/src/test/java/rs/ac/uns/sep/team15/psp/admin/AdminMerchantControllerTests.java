package rs.ac.uns.sep.team15.psp.admin;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import rs.ac.uns.sep.team15.psp.auth.AuthenticatedUser;
import rs.ac.uns.sep.team15.psp.audit.AuditAction;
import rs.ac.uns.sep.team15.psp.audit.PspAuditEventRepository;
import rs.ac.uns.sep.team15.psp.email.EmailJob;
import rs.ac.uns.sep.team15.psp.email.MerchantEmail;
import rs.ac.uns.sep.team15.psp.email.MerchantEmailOutbox;
import rs.ac.uns.sep.team15.psp.email.MerchantEmailRepository;
import rs.ac.uns.sep.team15.psp.email.MerchantEmailStatus;
import rs.ac.uns.sep.team15.psp.email.SecretCipher;
import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.support.MutableClock;
import rs.ac.uns.sep.team15.psp.support.TestClockConfig;
import rs.ac.uns.sep.team15.psp.user.PspRole;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class AdminMerchantControllerTests {

    private static final Instant NOW = Instant.parse("2027-01-15T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private PspUserRepository users;

    @Autowired
    private MerchantRepository merchants;

    @Autowired
    private MerchantEmailRepository merchantEmails;

    @Autowired
    private SecretCipher secretCipher;

    @Autowired
    private MerchantEmailOutbox emailOutbox;

    @Autowired
    private MutableClock clock;

    @BeforeEach
    void resetClock() {
        clock.set(NOW);
    }

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Autowired
    private PspAuditEventRepository auditEvents;

    @Test
    void createsMerchantAndReturnsCreatedResource() throws Exception {
        String adminEmail = "admin-" + UUID.randomUUID() + "@example.com";
        PspUser admin = users.saveAndFlush(new PspUser(adminEmail, "not-used", PspRole.SUPER_ADMIN,
                Instant.now()));
        String merchantEmail = "contact-" + UUID.randomUUID() + "@example.com";

        mvc.perform(post("/api/admin/merchants")
                        .with(authentication(adminAuthentication(admin)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\" Parking System \",\"email\":\"" + merchantEmail
                                + "\",\"taxId\":\"123456789\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.name").value("Parking System"))
                .andExpect(jsonPath("$.contactEmail").value(merchantEmail))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.tempPassword").doesNotExist());

        Merchant merchant = merchants.findAll().stream()
                .filter(candidate -> candidate.getContactEmail().equals(merchantEmail))
                .findFirst().orElseThrow();
        PspUser merchantUser = users.findByEmail(merchantEmail).orElseThrow();
        MerchantEmail email = merchantEmails.findAll().stream()
                .filter(candidate -> candidate.getRecipient().equals(merchantEmail))
                .findFirst().orElseThrow();

        assertThat(merchant.getCreatedBy()).isEqualTo(admin.getId());
        assertThat(auditEvents.findAll().stream()
                .anyMatch(event -> event.getAction() == AuditAction.MERCHANT_CREATED
                        && merchant.getId().equals(event.getResourceId()))).isTrue();
        assertThat(merchantUser.getRole()).isEqualTo(PspRole.MERCHANT);
        assertThat(merchantUser.getMerchantId()).isEqualTo(merchant.getId());
        assertThat(merchantUser.isMustChangePassword()).isTrue();
        assertThat(merchantUser.getTempPasswordExpiresAt()).isEqualTo(merchant.getCreatedAt().plusSeconds(72 * 60 * 60));
        assertThat(email.getStatus()).isEqualTo(MerchantEmailStatus.PENDING);
        assertThat(email.getTempPasswordEnc()).isNotBlank();
        String decryptedPassword = secretCipher.decrypt(email.getTempPasswordEnc());
        assertThat(passwordEncoder.matches(decryptedPassword, merchantUser.getPasswordHash())).isTrue();

        EmailJob firstAttempt = emailOutbox.claimBatch(20).stream()
                .filter(job -> job.recipient().equals(merchantEmail))
                .findFirst().orElseThrow();
        assertThat(firstAttempt.tempPassword()).isEqualTo(decryptedPassword);
        emailOutbox.markFailed(firstAttempt.id(), "MailSendException");
        MerchantEmail retry = merchantEmails.findById(firstAttempt.id()).orElseThrow();
        assertThat(retry.getAttempts()).isEqualTo(1);
        assertThat(retry.getLastError()).isEqualTo("MailSendException");
        assertThat(retry.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(30));
        assertThat(retry.getTempPasswordEnc()).isNotBlank();

        clock.advance(Duration.ofSeconds(30));
        EmailJob retryAttempt = emailOutbox.claimBatch(20).stream()
                .filter(job -> job.recipient().equals(merchantEmail))
                .findFirst().orElseThrow();
        assertThat(retryAttempt.tempPassword()).isEqualTo(decryptedPassword);
        emailOutbox.markSent(retryAttempt.id());
        MerchantEmail sent = merchantEmails.findById(firstAttempt.id()).orElseThrow();
        assertThat(sent.getStatus()).isEqualTo(MerchantEmailStatus.SENT);
        assertThat(sent.getTempPasswordEnc()).isNull();
        assertThat(sent.getSentAt()).isEqualTo(NOW.plusSeconds(30));
    }

    @Test
    void duplicateMerchantAndExistingUserEmailsReturnConflict() throws Exception {
        PspUser admin = createAdmin();
        String merchantEmail = "merchant-" + UUID.randomUUID() + "@example.com";

        submitMerchant(admin, merchantEmail).andExpect(status().isCreated());
        submitMerchant(admin, merchantEmail)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Klijent sa ovom email adresom već postoji."));
        submitMerchant(admin, admin.getEmail()).andExpect(status().isConflict());

        assertThat(merchants.findAll().stream()
                .filter(merchant -> merchant.getContactEmail().equals(merchantEmail))).hasSize(1);
    }

    @Test
    void merchantCannotCreateMerchant() throws Exception {
        mvc.perform(post("/api/admin/merchants")
                        .with(user("merchant").roles("MERCHANT"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Parking System\",\"email\":\"ops@parking.example\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsMissingMerchantDetails() throws Exception {
        mvc.perform(post("/api/admin/merchants")
                        .with(user("admin").roles("SUPER_ADMIN"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.email").exists());
    }

    @Test
    void rejectsMalformedContactEmail() throws Exception {
        mvc.perform(post("/api/admin/merchants")
                        .with(user("admin").roles("SUPER_ADMIN"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Parking System\",\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists());
    }

    private static UsernamePasswordAuthenticationToken adminAuthentication(PspUser admin) {
        return UsernamePasswordAuthenticationToken.authenticated(
                new AuthenticatedUser(admin.getId(), admin.getEmail(), admin.getRole(), false), null,
                List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")));
    }

    private PspUser createAdmin() {
        String email = "admin-" + UUID.randomUUID() + "@example.com";
        return users.saveAndFlush(new PspUser(email, "not-used", PspRole.SUPER_ADMIN, Instant.now()));
    }

    private ResultActions submitMerchant(PspUser admin, String email) throws Exception {
        return mvc.perform(post("/api/admin/merchants")
                .with(authentication(adminAuthentication(admin)))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Parking System\",\"email\":\"" + email
                        + "\",\"taxId\":\"123456789\"}"));
    }
}