package rs.ac.uns.sep.team15.psp.bank.config;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HmacSignerTests {

    @Test
    void signsRequestComponentsAndMatchesOnlyTheExactSignature() {
        HmacSigner signer = new HmacSigner();
        byte[] body = "{\"amount\":10}".getBytes(StandardCharsets.UTF_8);

        String signature = signer.sign("shared-secret", "1700000000", "POST", "/payments?mode=card", body);

        assertThat(signature).matches("[0-9a-f]{64}");
        assertThat(signer.matches(signature,
                signer.sign("shared-secret", "1700000000", "POST", "/payments?mode=card", body))).isTrue();
        assertThat(signer.matches(signature,
                signer.sign("shared-secret", "1700000001", "POST", "/payments?mode=card", body))).isFalse();
        assertThat(signer.matches(signature,
                signer.sign("shared-secret", "1700000000", "POST", "/payments?mode=card", new byte[0]))).isFalse();
        assertThat(signer.sign("other-secret", "1700000000", "POST", "/payments?mode=card", body))
                .isNotEqualTo(signature);
        assertThat(signer.sign("shared-secret", "1700000000", "PUT", "/payments?mode=card", body))
                .isNotEqualTo(signature);
        assertThat(signer.sign("shared-secret", "1700000000", "POST", "/payments", body))
                .isNotEqualTo(signature);
    }
}