package rs.ac.uns.sep.team15.psp.email;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MerchantEmailStateTests {

    private static final Instant NOW = Instant.parse("2027-01-15T10:00:00Z");

    @Test
    void failuresBackOffAndClearSecretAfterFinalAttempt() {
        MerchantEmail email = newPendingEmail();

        for (int attempt = 1; attempt <= 8; attempt++) {
            email.markFailed(NOW, "MailSendException", 9);
        }

        assertThat(email.getAttempts()).isEqualTo(8);
        assertThat(email.getStatus()).isEqualTo(MerchantEmailStatus.PENDING);
        assertThat(email.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(60 * 60));
        assertThat(email.getTempPasswordEnc()).isEqualTo("encrypted-password");

        email.markFailed(NOW, "MailSendException", 9);

        assertThat(email.getAttempts()).isEqualTo(9);
        assertThat(email.getStatus()).isEqualTo(MerchantEmailStatus.FAILED);
        assertThat(email.getTempPasswordEnc()).isNull();
        email.markSent(NOW);
        assertThat(email.getStatus()).isEqualTo(MerchantEmailStatus.FAILED);
    }

    @Test
    void successfulDeliveryClearsSecretAndRemainsTerminal() {
        MerchantEmail email = newPendingEmail();

        email.markSent(NOW);
        email.markFailed(NOW, "Late failure", 8);

        assertThat(email.getStatus()).isEqualTo(MerchantEmailStatus.SENT);
        assertThat(email.getSentAt()).isEqualTo(NOW);
        assertThat(email.getTempPasswordEnc()).isNull();
        assertThat(email.getAttempts()).isZero();
    }

    private static MerchantEmail newPendingEmail() {
        return MerchantEmail.accountCreated(UUID.randomUUID(), "Merchant", "merchant@example.com",
                "encrypted-password", NOW.plusSeconds(72 * 60 * 60), NOW);
    }
}