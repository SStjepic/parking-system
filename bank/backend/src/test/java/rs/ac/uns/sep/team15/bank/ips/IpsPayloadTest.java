package rs.ac.uns.sep.team15.bank.ips;

import static org.junit.jupiter.api.Assertions.*;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import rs.ac.uns.sep.team15.bank.common.exception.BadRequestException;
import rs.ac.uns.sep.team15.bank.ips.service.IpsQrImage;
import rs.ac.uns.sep.team15.bank.ips.validation.IpsPayload;

class IpsPayloadTest {
    private static final String VALID = "K:PR|V:01|C:1|R:840000000095584510|N:Parking Service|I:RSD100,00|SF:221|S:Parking payment|RO:00123";

    @Test
    void acceptsPrFieldsAmountsAndOptionalReferences() {
        assertEquals("00123", IpsPayload.validate(VALID).get("RO"));
        for (String amount : new String[] { "100,", "100,1", "100,12", "0,01" }) {
            assertDoesNotThrow(() -> IpsPayload.validate(VALID.replace("100,00", amount)));
        }
        assertDoesNotThrow(() -> IpsPayload.validate(VALID.replace("RO:00123", "RO:9714123412")));
        assertDoesNotThrow(() -> IpsPayload.validate(VALID.replace("RO:00123", "RO:9754567812F48K012")));
        assertDoesNotThrow(() -> IpsPayload.validate(VALID.replace("|RO:00123", "")));
        assertDoesNotThrow(() -> IpsPayload.validate(VALID.replace("RO:00123", "RL:ABC123")));
    }

    @Test
    void rejectsMalformedOrUnsupportedPayloads() {
        String[] invalid = { " " + VALID, VALID + "|", VALID + "\n", VALID.replace("K:PR", "K:EK"),
            VALID.replace("V:01", "V:02"), VALID.replace("C:1", "C:2"), VALID + "|R:840000000095584510",
            VALID + "|UNKNOWN:value", VALID.replace("R:840000000095584510", "R:840-955845-10"),
            VALID.replace("R:840000000095584510", "R:840000000095584511"), VALID.replace("100,00", "100.00"),
            VALID.replace("100,00", "0,00"), VALID.replace("100,00", "100,001"), VALID.replace("100,00", "1000000000000,"), VALID.replace("RSD", "EUR"),
            VALID.replace("SF:221", "SF:999"), VALID.replace("N:Parking Service", "N:"),
            VALID.replace("N:Parking Service", "N:" + "A".repeat(71)), VALID.replace("S:Parking payment", "S:one\ntwo"),
            VALID.replace("RO:00123", "RO:9714123413"), VALID + "|RL:ABC", VALID.replace("N:Parking Service", "N:Parking 🅿") };
        for (String payload : invalid) assertThrows(BadRequestException.class, () -> IpsPayload.validate(payload), payload);
    }

    @Test
    void pngDecodesToTheExactGeneratedUtf8Payload() throws Exception {
        String payload = IpsPayload.generate("840000000095584510", "Čigra Parking", new BigDecimal("123.45"), "001234");
        var image = ImageIO.read(new ByteArrayInputStream(IpsQrImage.png(payload)));
        int[] pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
        var bitmap = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(image.getWidth(), image.getHeight(), pixels)));
        assertEquals(payload, new MultiFormatReader().decode(bitmap).getText());
    }
}
