package rs.ac.uns.sep.team15.parkingsystem.notification.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.PropertySourcesPropertyResolver;

import static org.assertj.core.api.Assertions.assertThat;

class SessionReminderMailConfigurationTests {

    @Test
    void usesParkingSmtpSettingsAndPspEquivalentTransportDefaults() throws IOException {
        Properties applicationProperties = new Properties();
        try (InputStream propertiesStream = getClass().getResourceAsStream("/application.properties")) {
            applicationProperties.load(propertiesStream);
        }

        MutablePropertySources propertySources = new MutablePropertySources();
        propertySources.addFirst(new MapPropertySource("test", Map.of(
                "PARKING_SMTP_HOST", "smtp.example.test",
                "PARKING_SMTP_PORT", "587",
                "PARKING_SMTP_USERNAME", "sender@example.test",
                "PARKING_SMTP_PASSWORD", "test-password",
                "PARKING_EMAIL_FROM", "sender@example.test")));
        propertySources.addLast(new PropertiesPropertySource("application", applicationProperties));
        PropertySourcesPropertyResolver resolver = new PropertySourcesPropertyResolver(propertySources);

        assertThat(resolver.getProperty("spring.mail.host")).isEqualTo("smtp.example.test");
        assertThat(resolver.getProperty("spring.mail.port")).isEqualTo("587");
        assertThat(resolver.getProperty("spring.mail.username")).isEqualTo("sender@example.test");
        assertThat(resolver.getProperty("spring.mail.password")).isEqualTo("test-password");
        assertThat(resolver.getProperty("app.notifications.email-from")).isEqualTo("sender@example.test");
        assertThat(resolver.getProperty("spring.mail.properties.mail.smtp.auth")).isEqualTo("true");
        assertThat(resolver.getProperty("spring.mail.properties.mail.smtp.starttls.enable")).isEqualTo("true");
        assertThat(resolver.getProperty("spring.mail.properties.mail.smtp.starttls.required")).isEqualTo("true");
        assertThat(resolver.getProperty("spring.mail.properties.mail.smtp.connectiontimeout")).isEqualTo("5000");
        assertThat(resolver.getProperty("spring.mail.properties.mail.smtp.timeout")).isEqualTo("5000");
        assertThat(resolver.getProperty("spring.mail.properties.mail.smtp.writetimeout")).isEqualTo("5000");
    }
}