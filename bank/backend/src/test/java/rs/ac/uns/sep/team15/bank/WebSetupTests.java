package rs.ac.uns.sep.team15.bank;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.common.exception.InternalServerErrorException;
import rs.ac.uns.sep.team15.bank.common.exception.NotFoundException;


@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(WebSetupTests.TestController.class)
class WebSetupTests {

    private static final String BASE = "/api/bank/pay/test/setup";

    @Autowired
    private MockMvc mvc;

    @Test
    void permitsAnonymousReadsAndWritesToThePaymentFormAreaWithoutCsrf() throws Exception {
        mvc.perform(get(BASE)).andExpect(status().isOk());
        mvc.perform(post(BASE).contentType("application/json").content("{}"))
                .andExpect(status().isOk());
    }

    @Test
    void allowsLocalFrontendPreflight() throws Exception {
        for (int port : new int[]{5171, 5172, 5173}) {
            mvc.perform(options(BASE)
                            .header("Origin", "http://localhost:" + port)
                            .header("Access-Control-Request-Method", "POST")
                            .header("Access-Control-Request-Headers", "Content-Type"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:" + port));
        }
    }

    @Test
    void mapsCustomClientErrors() throws Exception {
        mvc.perform(get(BASE + "/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("Resource not found"));
        mvc.perform(get(BASE + "/bad-request"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void hidesInternalDetailsForCustomAndUnexpectedFailures() throws Exception {
        for (String path : new String[]{"server-error", "unexpected"}) {
            mvc.perform(get(BASE + "/" + path))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value(500))
                    .andExpect(jsonPath("$.message").value("Internal server error"));
        }
    }

    @Test
    void preservesFrameworkErrors() throws Exception {
        mvc.perform(get("/api/bank/pay/missing-route"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
        mvc.perform(put(BASE))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("Allow"))
                .andExpect(jsonPath("$.code").value(405));
        mvc.perform(post(BASE).contentType("application/json").content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void everythingOutsideTheOpenAreasIsClosed() throws Exception {
        for (String path : new String[]{"/missing-route", "/api/test/closed", "/api/bank/payments-other",
                "/api/bank/admin"}) {
            mvc.perform(get(path))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(401))
                    .andExpect(jsonPath("$.message").value("Unauthorized"));
        }
    }

    @Test
    void pspEndpointsRequireASignedRequest() throws Exception {
        mvc.perform(post("/api/bank/payments").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mvc.perform(get("/api/bank/payments/status?stan=1"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/bank/payments/some-id/reversal").contentType("application/json").content("{}")
                        .header("X-Merchant-Id", "MRC-DOES-NOT-EXIST")
                        .header("X-Timestamp", "1")
                        .header("X-Signature", "0".repeat(64)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void healthEndpointIsNotBehindAuthentication() throws Exception {
        int statusCode = mvc.perform(get("/actuator/health")).andReturn().getResponse().getStatus();
        assertNotEquals(401, statusCode);
        assertNotEquals(403, statusCode);
    }

    @RestController
    static class TestController {
        @GetMapping(BASE)
        String get() {
            return "OK";
        }

        @PostMapping(BASE)
        String post(@RequestBody java.util.Map<String, Object> body) {
            return "OK";
        }

        @GetMapping(BASE + "/not-found")
        void notFound() {
            throw new NotFoundException("Resource not found");
        }

        @GetMapping(BASE + "/bad-request")
        void badRequest() {
            throw new BadRequestException("Invalid request");
        }

        @GetMapping(BASE + "/server-error")
        void serverError() {
            throw new InternalServerErrorException("Private database details");
        }

        @GetMapping(BASE + "/unexpected")
        void unexpected() {
            throw new IllegalStateException("Private implementation details");
        }
    }
}