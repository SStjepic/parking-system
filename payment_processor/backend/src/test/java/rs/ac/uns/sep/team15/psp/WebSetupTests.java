package rs.ac.uns.sep.team15.psp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.psp.integration.CredentialGenerator;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegration;
import rs.ac.uns.sep.team15.psp.integration.MerchantIntegrationRepository;
import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;
import rs.ac.uns.sep.team15.psp.transactions.repository.PspTransactionRepository;
import rs.ac.uns.sep.team15.psp.user.PspRole;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;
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

import rs.ac.uns.sep.team15.psp.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.psp.common.exception.InternalServerErrorException;
import rs.ac.uns.sep.team15.psp.common.exception.NotFoundException;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(WebSetupTests.TestController.class)
class WebSetupTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private PspUserRepository users;
    @Autowired
    private MerchantRepository merchants;
    @Autowired
    private MerchantIntegrationRepository integrations;
    @Autowired
    private PspTransactionRepository transactions;
    @Autowired
    private CredentialGenerator credentials;

    @Test
    void merchantStatusRequiresTheOwningApiKey() throws Exception {
        Instant now = Instant.now();
        var admin = users.save(new PspUser("status-admin@example.test", "unused", PspRole.SUPER_ADMIN, now));
        var owner = merchants.save(new Merchant("Owner", "status-owner@example.test", admin.getId(), now, null));
        var other = merchants.save(new Merchant("Other", "status-other@example.test", admin.getId(), now, null));
        String ownerKey = keyFor(owner, now);
        String otherKey = keyFor(other, now);
        String order = UUID.randomUUID().toString();
        var payment = transactions.save(PspTransaction.create(owner.getId(), order, new BigDecimal("100.00"),
                "RSD", now, UUID.randomUUID().toString(), now.minusSeconds(1), now.minusSeconds(60)));
        String path = "/api/merchant/transactions/" + order;

        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", "Bearer " + otherKey)).andExpect(status().isNotFound());
        mvc.perform(get(path).header("Authorization", "Bearer " + ownerKey))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.pspTransactionId").value(payment.getId().toString()))
                .andExpect(jsonPath("$.status").value("EXPIRED"));
    }

    private String keyFor(Merchant merchant, Instant now) {
        String key = credentials.generateApiKey();
        var integration = new MerchantIntegration(merchant.getId(), now);
        integration.rotateApiKey(credentials.sha256Hex(key), "test-key", now);
        integrations.save(integration);
        return key;
    }

    @Test
    void deniesAnonymousRequestsByDefault() throws Exception {
        mvc.perform(get("/test/setup"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mvc.perform(get("/test/setup").with(user("test"))).andExpect(status().isOk());
        mvc.perform(post("/test/setup").with(user("test")).with(csrf())
                        .contentType("application/json").content("{}"))
                .andExpect(status().isOk());
    }

    @Test
    void allowsLocalFrontendPreflight() throws Exception {
        for (int port : new int[]{5171, 5172, 5173}) {
            mvc.perform(options("/test/setup")
                            .header("Origin", "http://localhost:" + port)
                            .header("Access-Control-Request-Method", "POST")
                            .header("Access-Control-Request-Headers", "Content-Type"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:" + port));
        }
    }

    @Test
    void mapsCustomClientErrors() throws Exception {
        mvc.perform(get("/test/setup/not-found").with(user("test")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("Resource not found"));
        mvc.perform(get("/test/setup/bad-request").with(user("test")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void hidesInternalDetailsForCustomAndUnexpectedFailures() throws Exception {
        for (String path : new String[]{"server-error", "unexpected"}) {
            mvc.perform(get("/test/setup/" + path).with(user("test")))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value(500))
                    .andExpect(jsonPath("$.message").value("Internal server error"));
        }
    }

    @Test
    void preservesFrameworkErrors() throws Exception {
        mvc.perform(get("/missing-route").with(user("test")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
        mvc.perform(put("/test/setup").with(user("test")).with(csrf()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("Allow"))
                .andExpect(jsonPath("$.code").value(405));
        mvc.perform(post("/test/setup").with(user("test")).with(csrf())
                        .contentType("application/json").content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @RestController
    static class TestController {
        @GetMapping("/test/setup")
        String get() {
            return "OK";
        }

        @PostMapping("/test/setup")
        String post(@RequestBody java.util.Map<String, Object> body) {
            return "OK";
        }

        @GetMapping("/test/setup/not-found")
        void notFound() {
            throw new NotFoundException("Resource not found");
        }

        @GetMapping("/test/setup/bad-request")
        void badRequest() {
            throw new BadRequestException("Invalid request");
        }

        @GetMapping("/test/setup/server-error")
        void serverError() {
            throw new InternalServerErrorException("Private database details");
        }

        @GetMapping("/test/setup/unexpected")
        void unexpected() {
            throw new IllegalStateException("Private implementation details");
        }
    }
}
