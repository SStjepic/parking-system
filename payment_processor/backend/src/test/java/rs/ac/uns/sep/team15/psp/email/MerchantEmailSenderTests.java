package rs.ac.uns.sep.team15.psp.email;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.PropertySourcesPropertyResolver;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class MerchantEmailSenderTests {

    @Test
    void senderAddressFallsBackToConfiguredSmtpUsername() throws IOException {
        Properties applicationProperties = new Properties();
        try (InputStream propertiesStream = getClass().getResourceAsStream("/application.properties")) {
            applicationProperties.load(propertiesStream);
        }

        MutablePropertySources propertySources = new MutablePropertySources();
        propertySources.addFirst(new MapPropertySource("test", Map.of(
                "PSP_SMTP_USERNAME", "",
                "spring.mail.username", "sender@example.com")));
        propertySources.addLast(new PropertiesPropertySource("application", applicationProperties));

        String from = new PropertySourcesPropertyResolver(propertySources).getProperty("psp.email.from");

        assertThat(from).isEqualTo("sender@example.com");
    }

    @Test
    void sendsMerchantInvitationWithoutChangingCredentialContent() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MerchantEmailSender sender = new MerchantEmailSender(mailSender);
        ReflectionTestUtils.setField(sender, "from", "no-reply@psp.local");
        ReflectionTestUtils.setField(sender, "dashboardUrl", "http://localhost:5173");
        EmailJob job = new EmailJob(UUID.randomUUID(), "merchant@example.com", "Parking System",
                "TempPassword1234", Instant.parse("2027-01-15T10:00:00Z"));

        sender.sendAccountCreated(job);

        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(messageCaptor.capture());
        SimpleMailMessage message = messageCaptor.getValue();
        assertThat(message.getFrom()).isEqualTo("no-reply@psp.local");
        assertThat(message.getTo()).containsExactly("merchant@example.com");
        assertThat(message.getSubject()).isEqualTo("Vaš PSP nalog je kreiran");
        assertThat(message.getText()).contains("Parking System", "http://localhost:5173",
                "merchant@example.com", "TempPassword1234", "15.01.2027. 11:00");
    }
}