package rs.ac.uns.sep.team15.psp.email;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class MerchantEmailSender {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter
            .ofPattern("dd.MM.yyyy. HH:mm").withZone(ZoneId.of("Europe/Belgrade"));

    private final JavaMailSender mailSender;

    @Value("${psp.email.from}")
    private String from;

    @Value("${psp.dashboard-url}")
    private String dashboardUrl;

    public void sendAccountCreated(EmailJob job) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(job.recipient());
        message.setSubject("Vaš PSP nalog je kreiran");
        message.setText("""
                Poštovani,

                za klijenta "%s" kreiran je nalog na PSP platformi.

                Prijava: %s
                Korisničko ime: %s
                Privremena lozinka: %s

                Privremena lozinka važi do %s. Pri prvoj prijavi morate postaviti novu lozinku.
                """.formatted(job.merchantName(), dashboardUrl, job.recipient(),
                job.tempPassword(), FORMAT.format(job.tempPasswordExpiresAt())));
        mailSender.send(message);
    }
}