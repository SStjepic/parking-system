package rs.ac.uns.sep.team15.psp.email;

import java.util.Base64;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class SecretCipherTests {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void encryptsWithFreshNonceAndAuthenticatesCiphertext() {
        SecretCipher cipher = new SecretCipher(KEY);
        String first = cipher.encrypt("temporary-password");
        String second = cipher.encrypt("temporary-password");

        assertThat(first).isNotEqualTo(second);
        assertThat(cipher.decrypt(first)).isEqualTo("temporary-password");

        byte[] tampered = Base64.getDecoder().decode(first);
        tampered[tampered.length - 1] ^= 1;
        assertThatIllegalStateException()
                .isThrownBy(() -> cipher.decrypt(Base64.getEncoder().encodeToString(tampered)));
    }

    @Test
    void rejectsKeysThatAreNotExactly256Bits() {
        assertThatIllegalStateException().isThrownBy(() -> new SecretCipher(Base64.getEncoder()
                .encodeToString(new byte[31])));
    }
}