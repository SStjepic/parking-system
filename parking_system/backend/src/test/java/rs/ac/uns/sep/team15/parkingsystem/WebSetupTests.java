package rs.ac.uns.sep.team15.parkingsystem;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.ConflictException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.InternalServerErrorException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.NotFoundException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.PriceChangedException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.ServiceUnavailableException;
import rs.ac.uns.sep.team15.parkingsystem.common.exception.UnauthorizedException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(WebSetupTests.TestController.class)
class WebSetupTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void deniesAnonymousByDefault() throws Exception {
        mvc.perform(get("/test/setup"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(401));
        mvc.perform(post("/test/setup").with(csrf()).contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/missing-route")).andExpect(status().isUnauthorized());
    }

    @Test
    void requiresCsrfForAuthenticatedWrites() throws Exception {
        mvc.perform(get("/test/setup").with(user("user"))).andExpect(status().isOk());
        mvc.perform(post("/test/setup").with(user("user")).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(403));
        mvc.perform(post("/test/setup").with(user("user")).with(csrf().useInvalidToken())
                        .contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/test/setup").with(user("user")).with(csrf())
                        .contentType("application/json").content("{}"))
                .andExpect(status().isOk());
    }

    @Test
    void actuatorHealthIsAnonymous() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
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
        mvc.perform(get("/test/setup/not-found").with(user("user")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("Resource not found"));
        mvc.perform(get("/test/setup/bad-request").with(user("user")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        mvc.perform(get("/test/setup/unauthorized").with(user("user")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("Not allowed"));
        mvc.perform(get("/test/setup/conflict").with(user("user")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("Already exists"))
                .andExpect(jsonPath("$.price").doesNotExist());
        mvc.perform(get("/test/setup/price-changed").with(user("user")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.errors").isEmpty())
                .andExpect(jsonPath("$.price.amount").value("300.00"))
                .andExpect(jsonPath("$.price.currency").value("RSD"));
        mvc.perform(get("/test/setup/unavailable").with(user("user")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(503))
                .andExpect(jsonPath("$.message").value("Payment service unavailable, try again"));
    }

    @Test
    void h2WaitsForLocksLongerThanDefault() {
        // The 2 s default would break the concurrency tests, which hold row locks.
        assertThat(jdbc.queryForObject("select lock_timeout()", Integer.class)).isEqualTo(10000);
    }

    @Test
    void hidesInternalDetailsForCustomAndUnexpectedFailures() throws Exception {
        for (String path : new String[]{"server-error", "unexpected"}) {
            mvc.perform(get("/test/setup/" + path).with(user("user")))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value(500))
                    .andExpect(jsonPath("$.message").value("Internal server error"));
        }
    }

    @Test
    void preservesFrameworkErrors() throws Exception {
        mvc.perform(get("/missing-route").with(user("user")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
        mvc.perform(put("/test/setup").with(user("user")).with(csrf()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("Allow"))
                .andExpect(jsonPath("$.code").value(405));
        mvc.perform(post("/test/setup").with(user("user")).with(csrf())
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

        @GetMapping("/test/setup/unauthorized")
        void unauthorized() {
            throw new UnauthorizedException("Not allowed");
        }

        @GetMapping("/test/setup/conflict")
        void conflict() {
            throw new ConflictException("Already exists");
        }

        @GetMapping("/test/setup/price-changed")
        void priceChanged() {
            throw new PriceChangedException(new Money(new java.math.BigDecimal("300"), "RSD"));
        }

        @GetMapping("/test/setup/unavailable")
        void unavailable() {
            throw new ServiceUnavailableException("Private host details");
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
