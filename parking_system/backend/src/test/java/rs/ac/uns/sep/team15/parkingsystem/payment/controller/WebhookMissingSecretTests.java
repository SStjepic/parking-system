package rs.ac.uns.sep.team15.parkingsystem.payment.controller;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import rs.ac.uns.sep.team15.parkingsystem.support.TestWebhooks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** AC5.3a: parking starts without PSP_WEBHOOK_SECRET and rejects every webhook. */
@SpringBootTest(properties = "psp.webhook-signing-secret=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class WebhookMissingSecretTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void missingSecretRejectsEverything(CapturedOutput output) throws Exception {
        TestWebhooks.Event event = TestWebhooks.event(UUID.randomUUID(), "SUCCESS", "100.00", "2027-01-18T16:31:00Z");
        byte[] body = event.json().getBytes(StandardCharsets.UTF_8);
        String ts = String.valueOf(System.currentTimeMillis() / 1000);

        mvc.perform(post(WebhookController.PATH).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-Event-Id", event.eventId())
                        .header("X-Timestamp", ts)
                        .header("X-Signature", TestWebhooks.sign("any-key", ts, WebhookController.PATH, body)))
                .andExpect(status().isUnauthorized());

        assertThat(output).contains("PSP_WEBHOOK_SECRET is not set");
        assertThat(jdbc.queryForObject("select count(*) from webhook_events", Long.class)).isZero();
    }
}
