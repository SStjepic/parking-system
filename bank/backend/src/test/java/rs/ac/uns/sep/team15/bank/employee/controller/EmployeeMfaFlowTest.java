package rs.ac.uns.sep.team15.bank.employee.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import rs.ac.uns.sep.team15.bank.auth.mfa.TotpService;
import rs.ac.uns.sep.team15.bank.employee.EmployeeFixtures;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EmployeeMfaFlowTest {

    private static final String AUTH = "/api/employee/auth";
    private static final String NEW_PASSWORD = "Another-Strong-Pass-2027";

    @Autowired MockMvc mvc;
    @Autowired EmployeeFixtures fixtures;
    @Autowired BankEmployeeRepository employees;
    @Autowired TotpService totp;

    @BeforeEach
    void clean() {
        fixtures.reset();
    }

    private ResultActions postJson(String path, String token, String json) throws Exception {
        MockHttpServletRequestBuilder request = post(path).contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (json != null) {
            request.content(json);
        }
        return mvc.perform(request);
    }

    private ResultActions getWith(String path, String token) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + token));
    }

    private ResultActions login(String email, String password) throws Exception {
        return postJson(AUTH + "/login", null,
                "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }

    private ResultActions changePassword(String token, String current, String next) throws Exception {
        return postJson(AUTH + "/password", token,
                "{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}");
    }

    private static String codeBody(String code) {
        return "{\"code\":\"" + code + "\"}";
    }

    private static String read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }


    @Test
    void aNewEmployeeGoesFromTheTemporaryPasswordToAFullSession() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);

        String first = read(login(employee.getEmail(), EmployeeFixtures.PASSWORD).andExpect(status().isOk()), "$.token");
        String second = read(changePassword(first, EmployeeFixtures.PASSWORD, NEW_PASSWORD)
                .andExpect(jsonPath("$.phase").value("MFA_SETUP")), "$.token");

        ResultActions setup = postJson(AUTH + "/mfa/setup", second, null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.secret").isNotEmpty())
                .andExpect(jsonPath("$.otpauthUri").value(startsWith("otpauth://totp/")));
        String secret = read(setup, "$.secret");

        String code = totp.codeAt(secret, totp.currentStep());
        String full = read(postJson(AUTH + "/mfa/confirm", second, codeBody(code))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.phase").value("FULL")), "$.token");
        getWith("/api/employee/me", full).andExpect(status().isOk()).andExpect(jsonPath("$.mfaEnabled").value(true));

        String pending = read(login(employee.getEmail(), NEW_PASSWORD)
                .andExpect(jsonPath("$.phase").value("MFA_PENDING")), "$.token");
        getWith("/api/employee/me", pending).andExpect(status().isForbidden());
        postJson(AUTH + "/mfa/verify", pending, codeBody(code)).andExpect(status().isUnauthorized());

        String next = totp.codeAt(secret, totp.currentStep() + 1);
        String session = read(postJson(AUTH + "/mfa/verify", pending, codeBody(next))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("FULL")), "$.token");
        getWith("/api/employee/me", session).andExpect(status().isOk());
    }

    @Test
    void anAdministratorGetsAnAdministratorSession() throws Exception {
        BankEmployee admin = fixtures.enrolled(EmployeeRole.ADMIN);
        String pending = fixtures.token(admin, TokenPhase.MFA_PENDING);

        String full = read(postJson(AUTH + "/mfa/verify", pending, codeBody(fixtures.code(admin.getId(), 0)))
                .andExpect(status().isOk()), "$.token");

        getWith("/api/employee/me", full).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));
    }


    @Test
    void everyMfaEndpointAcceptsOnlyItsOwnPhase() throws Exception {
        BankEmployee unenrolled = fixtures.employee(EmployeeRole.EMPLOYEE, false, false);
        BankEmployee enrolled = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        String body = codeBody("123456");

        for (TokenPhase phase : new TokenPhase[]{TokenPhase.PASSWORD_CHANGE, TokenPhase.MFA_PENDING, TokenPhase.FULL}) {
            String token = fixtures.token(unenrolled, phase);
            postJson(AUTH + "/mfa/setup", token, null).andExpect(status().isForbidden());
            postJson(AUTH + "/mfa/confirm", token, body).andExpect(status().isForbidden());
        }
        for (TokenPhase phase : new TokenPhase[]{TokenPhase.PASSWORD_CHANGE, TokenPhase.MFA_SETUP, TokenPhase.FULL}) {
            postJson(AUTH + "/mfa/verify", fixtures.token(enrolled, phase), body).andExpect(status().isForbidden());
        }
    }

    @Test
    void withoutATokenEveryMfaEndpointIsClosed() throws Exception {
        mvc.perform(post(AUTH + "/mfa/setup")).andExpect(status().isUnauthorized());
        postJson(AUTH + "/mfa/confirm", null, codeBody("123456")).andExpect(status().isUnauthorized());
        postJson(AUTH + "/mfa/verify", null, codeBody("123456")).andExpect(status().isUnauthorized());
    }

    @Test
    void unknownPathsUnderMfaStayClosed() throws Exception {
        BankEmployee enrolled = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        postJson(AUTH + "/mfa/reset", fixtures.token(enrolled, TokenPhase.MFA_PENDING), null)
                .andExpect(status().isForbidden());
    }


    @Test
    void malformedCodesAreBadRequestsAndDoNotCountAsAttempts() throws Exception {
        BankEmployee enrolled = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        String token = fixtures.token(enrolled, TokenPhase.MFA_PENDING);

        for (String body : new String[]{"{}", "{\"code\":\"\"}", "{\"code\":\"12345\"}",
                "{\"code\":\"1234567\"}", "{\"code\":\"12345a\"}", "{"}) {
            postJson(AUTH + "/mfa/verify", token, body).andExpect(status().isBadRequest());
        }
        assertEquals(0, employees.findById(enrolled.getId()).orElseThrow().getMfaFailedAttempts());
    }

    @Test
    void aWrongCodeIsAnUnauthorizedAnswerWithTheSameShapeAsAWrongPassword() throws Exception {
        BankEmployee enrolled = fixtures.enrolled(EmployeeRole.EMPLOYEE);
        String token = fixtures.token(enrolled, TokenPhase.MFA_PENDING);

        postJson(AUTH + "/mfa/verify", token, codeBody(fixtures.wrongCode(enrolled.getId())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid credentials"));
    }
}