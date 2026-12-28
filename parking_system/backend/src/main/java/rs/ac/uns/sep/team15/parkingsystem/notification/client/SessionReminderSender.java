package rs.ac.uns.sep.team15.parkingsystem.notification.client;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import rs.ac.uns.sep.team15.parkingsystem.notification.service.ReminderJob;

@Component
@RequiredArgsConstructor
public class SessionReminderSender {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter
            .ofPattern("dd.MM.yyyy. HH:mm").withZone(ZoneId.of("Europe/Belgrade"));

    private final JavaMailSender mailSender;

    @Value("${app.notifications.email-from}")
    private String from;

    @Value("${app.notifications.public-url}")
    private String publicUrl;

    public void send(ReminderJob job) {
        String sessionUrl = publicUrl.replaceAll("/+$", "") + "/sessions/" + job.sessionId();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(job.recipient());
        message.setSubject("Podsjetnik: parking uskoro ističe");
        message.setText("""
                Poštovani,

                Vaš parking u zoni %s za vozilo %s ističe %s.

                Detalji sesije: %s
                """.formatted(job.zoneName(), job.licensePlate(), FORMAT.format(job.endTime()), sessionUrl));
        mailSender.send(message);
    }
}