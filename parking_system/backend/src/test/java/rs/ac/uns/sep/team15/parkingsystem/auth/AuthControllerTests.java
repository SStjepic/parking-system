package rs.ac.uns.sep.team15.parkingsystem.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import rs.ac.uns.sep.team15.parkingsystem.audit.AuditAction;
import rs.ac.uns.sep.team15.parkingsystem.audit.AuditEvent;
import rs.ac.uns.sep.team15.parkingsystem.audit.AuditEventRepository;
import rs.ac.uns.sep.team15.parkingsystem.support.MutableClock;
import rs.ac.uns.sep.team15.parkingsystem.support.TestClockConfig;
import rs.ac.uns.sep.team15.parkingsystem.user.User;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;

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
class AuthControllerTests {

    private static final String PASSWORD = "correct horse 1";
    private static final Instant NOW = Instant.parse("2027-01-15T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private UserRepository users;

    @Autowired
    private AuditEventRepository auditEvents;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void resetClock() {
        clock.set(NOW);
    }

    @Test
    void registerStoresBcryptHash() throws Exception {
        String email = randomEmail();

        register(email, PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.email").value(email));

        User user = users.findByEmail(email).orElseThrow();
        assertThat(user.getPasswordHash()).isNotEqualTo(PASSWORD).startsWith("$2");
        assertThat(passwordEncoder.matches(PASSWORD, user.getPasswordHash())).isTrue();
        assertThat(user.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void registerNormalizesEmailAndRejectsDuplicate() throws Exception {
        String local = "user-" + UUID.randomUUID();

        register("  " + local + "@X.rs ", PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(local + "@x.rs"));
        register(local.toUpperCase() + "@x.RS", PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        login(local + "@X.RS", PASSWORD, new MockHttpSession()).andExpect(status().isOk());
    }

    @Test
    void registerRejectsInvalidEmail() throws Exception {
        String tooLong = "a".repeat(64) + "@" + "b".repeat(63) + "." + "c".repeat(63) + "." + "d".repeat(59) + ".rs";
        assertThat(tooLong).hasSize(255);

        for (String email : List.of("not-an-email", "", tooLong)) {
            register(email, PASSWORD)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.email").exists());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "abcdefg, 400",
            "abcdefgh, 201",
            "12345678, 201",
            "'        ', 201",
            "a1xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx, 201",
            "a1xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx, 400",
            "a1ččččččččččččččččččččččččččččččččččč, 201",
            "a1čččččččččččččččččččččččččččččččččččč, 400",
    })
    void registerEnforcesPasswordPolicy(String password, int expectedStatus) throws Exception {
        ResultActions result = register(randomEmail(), password).andExpect(status().is(expectedStatus));
        if (expectedStatus == 400) {
            result.andExpect(jsonPath("$.errors.password").exists());
        }
    }

    @Test
    void passwordPolicyBoundariesAreBytesNotCharacters() {
        assertThat("a1" + "x".repeat(70)).hasSize(72);
        assertThat(("a1" + "č".repeat(35)).getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSize(72);
        assertThat(("a1" + "č".repeat(36)).getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSize(74);
    }

    @Test
    void loginRequiresCsrf() throws Exception {
        String email = registered();

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(json(email, PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void loginChangesSessionId() throws Exception {
        String email = registered();
        MockHttpSession session = new MockHttpSession();
        String before = session.getId();

        // Like a browser that sends its existing session cookie; Spring only rotates a requested, valid session.
        MvcResult result = mvc.perform(post("/api/auth/login").session(session).with(csrf())
                        .with(request -> {
                            request.setRequestedSessionId(before);
                            request.setRequestedSessionIdValid(true);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON).content(json(email, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andReturn();

        assertThat(result.getRequest().getSession(false).getId()).isNotEqualTo(before);
    }

    @Test
    void loginRejectsOverlongPasswordWithoutServerError() throws Exception {
        login(registered(), "a1" + "x".repeat(71), new MockHttpSession())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void loginFailuresLookIdentical() throws Exception {
        String email = registered();
        String wrongPassword = failedLoginBody(email, "wrong password 1");
        String unknownEmail = failedLoginBody(randomEmail(), PASSWORD);

        String locked = registered();
        for (int i = 0; i < 10; i++) {
            failedLoginBody(locked, "wrong password 1");
        }
        String lockedWithCorrectPassword = failedLoginBody(locked, PASSWORD);

        assertThat(wrongPassword).contains("\"code\":401");
        assertThat(unknownEmail).isEqualTo(wrongPassword);
        assertThat(lockedWithCorrectPassword).isEqualTo(wrongPassword);
    }

    @Test
    void locksAfterTenFailuresForThirtyMinutes() throws Exception {
        String email = registered();
        for (int i = 0; i < 9; i++) {
            failedLoginBody(email, "wrong password 1");
        }
        assertThat(users.findByEmail(email).orElseThrow().isLocked(NOW)).isFalse();

        failedLoginBody(email, "wrong password 1");
        assertThat(actions(email)).contains(AuditAction.ACCOUNT_LOCKED);

        login(email, PASSWORD, new MockHttpSession()).andExpect(status().isUnauthorized());
        clock.advance(Duration.ofMinutes(30).minusSeconds(1));
        login(email, PASSWORD, new MockHttpSession()).andExpect(status().isUnauthorized());
        clock.advance(Duration.ofSeconds(1));
        login(email, PASSWORD, new MockHttpSession()).andExpect(status().isOk());
    }

    @Test
    void failuresWhileLockedDoNotExtendTheLock() throws Exception {
        String email = registered();
        for (int i = 0; i < 10; i++) {
            failedLoginBody(email, "wrong password 1");
        }
        clock.advance(Duration.ofMinutes(29));
        failedLoginBody(email, "wrong password 1");
        clock.advance(Duration.ofMinutes(1));

        login(email, PASSWORD, new MockHttpSession()).andExpect(status().isOk());
    }

    @Test
    void successResetsFailureCounter() throws Exception {
        String email = registered();
        for (int i = 0; i < 9; i++) {
            failedLoginBody(email, "wrong password 1");
        }
        login(email, PASSWORD, new MockHttpSession()).andExpect(status().isOk());
        for (int i = 0; i < 9; i++) {
            failedLoginBody(email, "wrong password 1");
        }

        login(email, PASSWORD, new MockHttpSession()).andExpect(status().isOk());
    }

    @Test
    void meReturnsUserOrJson401() throws Exception {
        mvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(401));

        String email = registered();
        MockHttpSession session = loggedIn(email);
        String id = users.findByEmail(email).orElseThrow().getId().toString();

        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void logoutInvalidatesSession() throws Exception {
        MockHttpSession session = loggedIn(registered());

        mvc.perform(post("/api/auth/logout").session(session).with(csrf()))
                .andExpect(status().isNoContent());

        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void writesAuditEvents() throws Exception {
        String email = registered();
        UUID userId = users.findByEmail(email).orElseThrow().getId();
        failedLoginBody(email, "wrong password 1");
        String unknown = randomEmail();
        failedLoginBody(unknown, PASSWORD);
        MockHttpSession session = loggedIn(email);
        mvc.perform(post("/api/auth/logout").session(session).with(csrf())).andExpect(status().isNoContent());

        List<AuditEvent> events = events(email);
        assertThat(events).extracting(AuditEvent::getAction).containsExactly(
                AuditAction.REGISTER, AuditAction.LOGIN_FAILURE, AuditAction.LOGIN_SUCCESS, AuditAction.LOGOUT);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.getActorUserId()).isEqualTo(userId);
            assertThat(event.getIpAddress()).isEqualTo("127.0.0.1");
            assertThat(event.getCreatedAt()).isEqualTo(NOW);
        });

        assertThat(events(unknown)).singleElement().satisfies(event -> {
            assertThat(event.getAction()).isEqualTo(AuditAction.LOGIN_FAILURE);
            assertThat(event.getActorUserId()).isNull();
        });
    }

    private ResultActions register(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/register").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json(email, password)));
    }

    private ResultActions login(String email, String password, MockHttpSession session) throws Exception {
        return mvc.perform(post("/api/auth/login").session(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json(email, password)));
    }

    private String registered() throws Exception {
        String email = randomEmail();
        register(email, PASSWORD).andExpect(status().isCreated());
        return email;
    }

    private MockHttpSession loggedIn(String email) throws Exception {
        MvcResult result = login(email, PASSWORD, new MockHttpSession()).andExpect(status().isOk()).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private String failedLoginBody(String email, String password) throws Exception {
        return login(email, password, new MockHttpSession())
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
    }

    private List<AuditEvent> events(String email) {
        return auditEvents.findAll().stream()
                .filter(event -> email.equals(event.getActorEmail()))
                .sorted(java.util.Comparator.comparing(AuditEvent::getCreatedAt))
                .toList();
    }

    private List<AuditAction> actions(String email) {
        return events(email).stream().map(AuditEvent::getAction).toList();
    }

    private static String randomEmail() {
        return "user-" + UUID.randomUUID() + "@example.rs";
    }

    private static String json(String email, String password) {
        return JsonPath.parse("{}").put("$", "email", email).put("$", "password", password).jsonString();
    }
}
