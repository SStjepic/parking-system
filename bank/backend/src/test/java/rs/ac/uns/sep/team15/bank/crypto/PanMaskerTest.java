package rs.ac.uns.sep.team15.bank.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.crypto.service.PanMasker;

class PanMaskerTest {

    @Test
    void masksAllButLastFourDigits() {
        assertEquals("**** **** **** 1111", PanMasker.mask("4111111111111111"));
    }

    @Test
    void ignoresSpacesAndDashesInInput() {
        assertEquals("**** **** **** 1111", PanMasker.mask("4111 1111-1111 1111"));
    }

    @Test
    void shortOrNullInputIsFullyMasked() {
        assertEquals("****", PanMasker.mask(null));
        assertEquals("****", PanMasker.mask("123"));
    }
}