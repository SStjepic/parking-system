package rs.ac.uns.sep.team15.psp.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import rs.ac.uns.sep.team15.psp.audit.AuditAction;
import rs.ac.uns.sep.team15.psp.audit.PspAuditEvent;
import rs.ac.uns.sep.team15.psp.audit.PspAuditEventRepository;
import rs.ac.uns.sep.team15.psp.email.MerchantEmailRepository;
import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.support.MutableClock;
import rs.ac.uns.sep.team15.psp.support.TestClockConfig;
import rs.ac.uns.sep.team15.psp.user.PspRole;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:psp_auth;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1")
class AuthControllerTests {

    private static final String PASSWORD = "StrongPassword1234";
    private static final Instant NOW = Instant.parse("2027-01-15T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private PspUserRepository users;

    @Autowired
    private PspAuditEventRepository auditEvents;

    @Autowired
    private MerchantRepository merchants;

    @Autowired
    private MerchantEmailRepository merchantEmails;

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @BeforeEach
    void resetDatabaseAndClock() {
        merchantEmails.deleteAll();
        auditEvents.deleteAll();
        users.deleteAll(users.findAll().stream()
                .filter(user -> user.getRole() == PspRole.MERCHANT).toList());
        merchants.deleteAll();
        users.deleteAll();
        clock.set(NOW);
    }

    @Test
    void csrfEndpointSetsTokenCookieAndLoginRequiresToken() throws Exception {
        String email = createUser();

        mvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isNoContent())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie()
                        .exists("XSRF-TOKEN"));

        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(email, PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void loggedInSuperAdminCanAccessAdminEndpoint() throws Exception {
        String email = createUser();
        MockHttpSession session = new MockHttpSession();
        String previousSessionId = session.getId();

        MvcResult result = mvc.perform(post("/api/auth/login").session(session).with(csrf())
                        .with(request -> {
                            request.setRequestedSessionId(previousSessionId);
                            request.setRequestedSessionIdValid(true);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(email, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("SUPER_ADMIN"))
                .andReturn();

        MockHttpSession authenticatedSession = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(authenticatedSession.getId()).isNotEqualTo(previousSessionId);

        mvc.perform(get("/api/auth/me").session(authenticatedSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        mvc.perform(post("/api/admin/merchants").session(authenticatedSession).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Parking System\",\"email\":\"ops@parking.example\",\"taxId\":\"123456789\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Parking System"))
                .andExpect(jsonPath("$.contactEmail").value("ops@parking.example"));
        assertThat(events(email)).extracting(PspAuditEvent::getAction)
                .contains(AuditAction.MERCHANT_CREATED);
    }

    @Test
    void loggedInMerchantCannotAccessAdminEndpoint() throws Exception {
        String adminEmail = createUser();
        PspUser admin = users.findByEmail(adminEmail).orElseThrow();
        String email = "merchant@example.com";
        Merchant merchant = merchants.saveAndFlush(new Merchant("Test Merchant", email, admin.getId(), NOW, null));
        users.saveAndFlush(PspUser.newMerchantUser(email, passwordEncoder.encode(PASSWORD),
                merchant.getId(), NOW, NOW.plus(Duration.ofHours(72))));
        MockHttpSession session = loggedIn(email);

        mvc.perform(post("/api/admin/merchants").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Parking System\",\"email\":\"ops@parking.example\"}"))
                .andExpect(status().isForbidden());
        assertThat(events(email)).extracting(PspAuditEvent::getAction)
                .doesNotContain(AuditAction.MERCHANT_CREATED);
    }

    @Test
    void merchantMustChangeTemporaryPasswordBeforeAccessingOtherEndpoints() throws Exception {
        String email = createMerchantUser("merchant@example.com", NOW.plus(Duration.ofHours(72)));
        MvcResult result = login(email, PASSWORD, new MockHttpSession())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);

        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true));
        mvc.perform(get("/api/private-resource").session(session))
                .andExpect(status().isForbidden());
    }

    @Test
    void merchantCanChangeTemporaryPasswordAndContinueWithUpdatedSession() throws Exception {
        String email = createMerchantUser("merchant@example.com", NOW.plus(Duration.ofHours(72)));
        MockHttpSession session = loggedIn(email);

        mvc.perform(post("/api/auth/password").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"NewPassword5678\"}"
                                .formatted(PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false));

        PspUser updated = users.findByEmail(email).orElseThrow();
        assertThat(updated.isMustChangePassword()).isFalse();
        assertThat(updated.getTempPasswordExpiresAt()).isNull();
        assertThat(updated.getPasswordChangedAt()).isEqualTo(NOW);
        assertThat(passwordEncoder.matches("NewPassword5678", updated.getPasswordHash())).isTrue();
        assertThat(events(email)).extracting(PspAuditEvent::getAction)
                .contains(AuditAction.PASSWORD_CHANGED);
        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false));
        mvc.perform(get("/api/private-resource").session(session))
                .andExpect(status().isNotFound());

        login(email, PASSWORD, new MockHttpSession()).andExpect(status().isUnauthorized());
        login(email, "NewPassword5678", new MockHttpSession())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false));
    }

    @Test
    void passwordChangeRejectsWrongCurrentPasswordAndWeakNewPassword() throws Exception {
        String email = createMerchantUser("merchant@example.com", NOW.plus(Duration.ofHours(72)));
        MockHttpSession session = loggedIn(email);

        mvc.perform(post("/api/auth/password").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"WrongPassword1234\",\"newPassword\":\"NewPassword5678\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/password").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"weak\"}"
                                .formatted(PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").exists());
        mvc.perform(post("/api/auth/password").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}"
                                .formatted(PASSWORD, PASSWORD)))
                .andExpect(status().isBadRequest());

        PspUser unchanged = users.findByEmail(email).orElseThrow();
        assertThat(unchanged.isMustChangePassword()).isTrue();
        assertThat(passwordEncoder.matches(PASSWORD, unchanged.getPasswordHash())).isTrue();
    }

    @Test
    void expiredTemporaryPasswordCannotCreateASession() throws Exception {
        String email = createMerchantUser("merchant@example.com", NOW);

        login(email, PASSWORD, new MockHttpSession()).andExpect(status().isUnauthorized());
    }

    @Test
    void temporaryPasswordChangeIsRejectedAfterTheSessionPasswordExpires() throws Exception {
        String email = createMerchantUser("merchant@example.com", NOW.plusSeconds(60));
        MockHttpSession session = loggedIn(email);
        clock.advance(Duration.ofSeconds(60));

        mvc.perform(post("/api/auth/password").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"NewPassword5678\"}"
                                .formatted(PASSWORD)))
                .andExpect(status().isUnauthorized());
        assertThat(users.findByEmail(email).orElseThrow().isMustChangePassword()).isTrue();
    }

    @Test
    void superAdminCannotUseMerchantTemporaryPasswordEndpoint() throws Exception {
        String email = createUser();
        MockHttpSession session = loggedIn(email);

        mvc.perform(post("/api/auth/password").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"NewPassword5678\"}"
                                .formatted(PASSWORD)))
                .andExpect(status().isForbidden());
    }

    @Test
    void wrongPasswordAndUnknownEmailHaveSameUnauthorizedResponse() throws Exception {
        String email = createUser();
        String wrongPassword = failedLogin(email, "WrongPassword1234");
        String unknownEmail = failedLogin("unknown@example.rs", PASSWORD);

        assertThat(wrongPassword).contains("Invalid email or password");
        assertThat(unknownEmail).isEqualTo(wrongPassword);
    }

    @Test
    void lockoutAfterTenFailuresExpiresAfterThirtyMinutes() throws Exception {
        String email = createUser();

        for (int attempt = 0; attempt < 10; attempt++) {
            failedLogin(email, "WrongPassword1234");
        }
        assertThat(users.findByEmail(email).orElseThrow().isLocked(NOW)).isTrue();
        assertThat(events(email)).extracting(PspAuditEvent::getAction).contains(AuditAction.ACCOUNT_LOCKED);

        login(email, PASSWORD, new MockHttpSession()).andExpect(status().isUnauthorized());
        clock.advance(Duration.ofMinutes(30));
        login(email, PASSWORD, new MockHttpSession()).andExpect(status().isOk());
    }

    @Test
    void meAndLogoutRequireAnAuthenticatedSession() throws Exception {
        mvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(401));

        String email = createUser();
        MockHttpSession session = loggedIn(email);
        mvc.perform(post("/api/auth/logout").session(session).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
        assertThat(events(email)).extracting(PspAuditEvent::getAction)
                .contains(AuditAction.LOGIN_SUCCESS, AuditAction.LOGOUT);
    }

    @Test
    void registrationIsNotAvailable() throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginRejectsMalformedRequestsAndOverlongUtf8Passwords() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists());

        String tooLongPassword = "a".repeat(37) + "č".repeat(18);
        mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("user@example.rs", tooLongPassword)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    private String createUser() {
        return createUser(PspRole.SUPER_ADMIN);
    }

    private String createUser(PspRole role) {
        String email = "user-" + UUID.randomUUID() + "@example.rs";
        users.saveAndFlush(new PspUser(email, passwordEncoder.encode(PASSWORD), role, clock.instant()));
        return email;
    }

    private String createMerchantUser(String email, Instant tempPasswordExpiresAt) {
        String adminEmail = createUser();
        PspUser admin = users.findByEmail(adminEmail).orElseThrow();
        Merchant merchant = merchants.saveAndFlush(new Merchant("Test Merchant", email, admin.getId(), NOW, null));
        users.saveAndFlush(PspUser.newMerchantUser(email, passwordEncoder.encode(PASSWORD),
                merchant.getId(), NOW, tempPasswordExpiresAt));
        return email;
    }

    private ResultActions login(String email, String password, MockHttpSession session) throws Exception {
        return mvc.perform(post("/api/auth/login").session(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginJson(email, password)));
    }

    private String failedLogin(String email, String password) throws Exception {
        return login(email, password, new MockHttpSession())
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
    }

    private MockHttpSession loggedIn(String email) throws Exception {
        MvcResult result = login(email, PASSWORD, new MockHttpSession())
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private List<PspAuditEvent> events(String email) {
        return auditEvents.findAll().stream()
                .filter(event -> email.equals(event.getActorEmail()))
                .sorted(java.util.Comparator.comparing(PspAuditEvent::getCreatedAt))
                .toList();
    }

    private String loginJson(String email, String password) {
        return "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password);
    }
}
