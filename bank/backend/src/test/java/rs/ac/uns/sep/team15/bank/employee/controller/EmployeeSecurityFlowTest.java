package rs.ac.uns.sep.team15.bank.employee.controller;

import static org.hamcrest.Matchers.containsString;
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
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jayway.jsonpath.JsonPath;

import rs.ac.uns.sep.team15.bank.employee.EmployeeFixtures;
import rs.ac.uns.sep.team15.bank.employee.model.BankEmployee;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeRole;
import rs.ac.uns.sep.team15.bank.employee.model.EmployeeStatus;
import rs.ac.uns.sep.team15.bank.employee.repository.BankEmployeeRepository;
import rs.ac.uns.sep.team15.bank.employee.security.TokenPhase;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(EmployeeSecurityFlowTest.Probes.class)
class EmployeeSecurityFlowTest {

    private static final String NEW_PASSWORD = "Another-Strong-Pass-2027";

    /** Stand-ins for the working areas that get their real endpoints in later commits. */
    @RestController
    static class Probes {
        @GetMapping("/api/employee/probe")
        String employeeArea() {
            return "employee";
        }

        @GetMapping("/api/admin/probe")
        String adminArea() {
            return "admin";
        }
    }

    @Autowired MockMvc mvc;
    @Autowired EmployeeFixtures fixtures;
    @Autowired BankEmployeeRepository employees;

    @BeforeEach
    void clean() {
        fixtures.reset();
    }

    private ResultActions get(String path, String token) throws Exception {
        var request = MockMvcRequestBuilders.get(path);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(request);
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/employee/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    private ResultActions changePassword(String token, String current, String next) throws Exception {
        return mvc.perform(post("/api/employee/auth/password").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + token)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}"));
    }

    private static String read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }

    // ---- sign-in over HTTP ----

    @Test
    void signInReturnsATokenOfTheNextPhaseAndNothingIsCached() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);
        login(employee.getEmail(), EmployeeFixtures.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.phase").value("PASSWORD_CHANGE"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());
    }

    @Test
    void aWrongPasswordAndAnUnknownAddressGetTheSameAnswer() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        String wrong = login(employee.getEmail(), "wrong-password-1")
                .andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
        String unknown = login("nobody@bank.example", "wrong-password-1")
                .andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
        assertEquals(wrong, unknown);
    }

    @Test
    void malformedSignInRequestsAreBadRequests() throws Exception {
        mvc.perform(post("/api/employee/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/employee/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/employee/auth/login").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theAccountIsLockedAfterFiveFailuresOverHttp() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        for (int i = 0; i < 5; i++) {
            login(employee.getEmail(), "wrong-password-1").andExpect(status().isUnauthorized());
        }
        login(employee.getEmail(), EmployeeFixtures.PASSWORD).andExpect(status().isUnauthorized());
    }

    // ---- the first sign-in, end to end ----

    @Test
    void aTemporaryPasswordCanOnlyBeUsedToChangeIt() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);
        String first = read(login(employee.getEmail(), EmployeeFixtures.PASSWORD).andExpect(status().isOk()), "$.token");

        get("/api/employee/probe", first).andExpect(status().isForbidden());
        get("/api/employee/me", first).andExpect(status().isForbidden());

        ResultActions changed = changePassword(first, EmployeeFixtures.PASSWORD, NEW_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("MFA_SETUP"));
        String second = read(changed, "$.token");

        changePassword(first, NEW_PASSWORD, "Yet-Another-Pass-2028").andExpect(status().isUnauthorized());
        get("/api/employee/probe", first).andExpect(status().isUnauthorized());

        changePassword(second, NEW_PASSWORD, "Yet-Another-Pass-2028").andExpect(status().isForbidden());
        get("/api/employee/probe", second).andExpect(status().isForbidden());

        login(employee.getEmail(), EmployeeFixtures.PASSWORD).andExpect(status().isUnauthorized());
        login(employee.getEmail(), NEW_PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("MFA_SETUP"));
    }

    @Test
    void aWeakNewPasswordIsRefusedWithTheReason() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, true, false);
        String token = read(login(employee.getEmail(), EmployeeFixtures.PASSWORD), "$.token");

        changePassword(token, EmployeeFixtures.PASSWORD, "short1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").exists());
        changePassword(token, "not-the-password-1", NEW_PASSWORD).andExpect(status().isBadRequest());
    }

    // ---- who may go where ----

    @Test
    void withoutATokenEveryWorkingAreaIsClosed() throws Exception {
        for (String path : new String[]{"/api/employee/probe", "/api/employee/me", "/api/admin/probe"}) {
            get(path, null).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void garbageInPlaceOfATokenIsRefused() throws Exception {
        get("/api/employee/probe", "garbage").andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.get("/api/employee/probe").header("Authorization", "Basic YWRtaW46YWRtaW4="))
                .andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.get("/api/employee/probe").header("Authorization", "Bearer "))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anEmployeeInAFullSessionOpensTheEmployeeAreaOnly() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        String token = fixtures.token(employee, TokenPhase.FULL);

        get("/api/employee/probe", token).andExpect(status().isOk());
        get("/api/employee/me", token).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(employee.getEmail()))
                .andExpect(jsonPath("$.role").value("EMPLOYEE"))
                .andExpect(jsonPath("$.mfaEnabled").value(true));
        get("/api/admin/probe", token).andExpect(status().isForbidden());
    }

    @Test
    void theAdministratorOpensTheAdminAreaButNotTheEmployeeArea() throws Exception {
        BankEmployee admin = fixtures.employee(EmployeeRole.ADMIN, false, true);
        String token = fixtures.token(admin, TokenPhase.FULL);

        get("/api/admin/probe", token).andExpect(status().isOk());
        get("/api/employee/me", token).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));
        get("/api/employee/probe", token).andExpect(status().isForbidden());
    }

    @Test
    void nothingBeforeTheFullSignInOpensAWorkingArea() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, false);
        BankEmployee admin = fixtures.employee(EmployeeRole.ADMIN, false, false);

        for (TokenPhase phase : new TokenPhase[]{TokenPhase.PASSWORD_CHANGE, TokenPhase.MFA_SETUP, TokenPhase.MFA_PENDING}) {
            get("/api/employee/probe", fixtures.token(employee, phase)).andExpect(status().isForbidden());
            get("/api/employee/me", fixtures.token(employee, phase)).andExpect(status().isForbidden());
            get("/api/admin/probe", fixtures.token(admin, phase)).andExpect(status().isForbidden());
        }
    }

    @Test
    void aFullSessionStopsWorkingWhenTheAccountIsDisabled() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        String token = fixtures.token(employee, TokenPhase.FULL);
        get("/api/employee/probe", token).andExpect(status().isOk());

        employee.setStatus(EmployeeStatus.DISABLED);
        employees.saveAndFlush(employee);

        get("/api/employee/probe", token).andExpect(status().isUnauthorized());
    }

    @Test
    void aTokenOfADeletedAccountIsRefused() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        String token = fixtures.token(employee, TokenPhase.FULL);
        employees.delete(employee);
        get("/api/employee/probe", token).andExpect(status().isUnauthorized());
    }

    @Test
    void aFullSessionDoesNotOpenThePspArea() throws Exception {
        BankEmployee employee = fixtures.employee(EmployeeRole.EMPLOYEE, false, true);
        String token = fixtures.token(employee, TokenPhase.FULL);
        mvc.perform(MockMvcRequestBuilders.get("/api/bank/payments/status?merchantId=x&stan=y&pspTimestamp=z")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void thePaymentPageIsStillOpenToCustomers() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/api/bank/pay/does-not-exist")).andExpect(status().isNotFound());
    }
}