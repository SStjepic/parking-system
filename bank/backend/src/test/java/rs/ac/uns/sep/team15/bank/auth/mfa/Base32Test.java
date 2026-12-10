package rs.ac.uns.sep.team15.bank.auth.mfa;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

import org.junit.jupiter.api.Test;

class Base32Test {

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    void encodesTheRfc4648TestVectorsWithoutPadding() {
        assertEquals("", Base32.encode(ascii("")));
        assertEquals("MY", Base32.encode(ascii("f")));
        assertEquals("MZXQ", Base32.encode(ascii("fo")));
        assertEquals("MZXW6", Base32.encode(ascii("foo")));
        assertEquals("MZXW6YQ", Base32.encode(ascii("foob")));
        assertEquals("MZXW6YTB", Base32.encode(ascii("fooba")));
        assertEquals("MZXW6YTBOI", Base32.encode(ascii("foobar")));
    }

    @Test
    void decodesWhatItEncodes() {
        SecureRandom random = new SecureRandom();
        for (int length = 0; length <= 40; length++) {
            byte[] data = new byte[length];
            random.nextBytes(data);
            assertArrayEquals(data, Base32.decode(Base32.encode(data)));
        }
    }

    @Test
    void decodingIgnoresCaseAndPadding() {
        assertArrayEquals(ascii("foobar"), Base32.decode("mzxw6ytboi"));
        assertArrayEquals(ascii("fo"), Base32.decode("MZXQ===="));
    }

    @Test
    void rejectsCharactersOutsideTheAlphabet() {
        assertThrows(IllegalArgumentException.class, () -> Base32.decode("MZXW1"));
        assertThrows(IllegalArgumentException.class, () -> Base32.decode("MZ XW"));
        assertThrows(IllegalArgumentException.class, () -> Base32.decode(null));
    }
}