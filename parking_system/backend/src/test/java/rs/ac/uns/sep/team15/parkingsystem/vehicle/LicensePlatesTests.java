package rs.ac.uns.sep.team15.parkingsystem.vehicle;

import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import rs.ac.uns.sep.team15.parkingsystem.vehicle.dto.CreateVehicleRequest;

import static org.assertj.core.api.Assertions.assertThat;

class LicensePlatesTests {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @Test
    void normalizesSpacesDashesAndCase() {
        assertThat(LicensePlates.normalize("ns 123-ab")).isEqualTo("NS123AB");
        assertThat(LicensePlates.normalize(" NS\t123 - AB ")).isEqualTo("NS123AB");
        assertThat(LicensePlates.normalize("čačak-1")).isEqualTo("ČAČAK1");
        assertThat(LicensePlates.normalize("ćžš 1")).isEqualTo("ĆŽŠ1");
        assertThat(LicensePlates.normalize("đ1")).isEqualTo("Đ1");
        assertThat(LicensePlates.normalize("Č1")).isEqualTo("Č1");
        assertThat(LicensePlates.normalize("č1")).isEqualTo("Č1");
        assertThat(LicensePlates.normalize(null)).isNull();
    }

    @Test
    void uppercasingIgnoresDefaultLocale() {
        Locale original = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr"));
        try {
            assertThat(LicensePlates.normalize("ti1")).isEqualTo("TI1");
        } finally {
            Locale.setDefault(original);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "A, false",
            "AB, true",
            "A-B, true",
            "ABCDEFGHIJKL, true",
            "AB-CD-EF-GH-IJ-KL, true",
            "ABCDEFGHIJKLM, false",
    })
    void acceptsLengthBoundaries(String raw, boolean valid) {
        assertThat(plateViolations(raw).isEmpty()).isEqualTo(valid);
    }

    @ParameterizedTest
    @ValueSource(strings = {"TÜAB123", "LÖ-AB 12", "京A12345", "НС123", "ABC·12"})
    void acceptsAnyCharacterSet(String raw) {
        assertThat(plateViolations(raw)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "- -", "\t-\n"})
    void rejectsEmpty(String raw) {
        assertThat(LicensePlates.normalize(raw)).isEmpty();
        assertThat(plateViolations(raw)).isNotEmpty();
    }

    @Test
    void rejectsMissing() {
        assertThat(plateViolations(null)).isNotEmpty();
    }

    private static Set<ConstraintViolation<CreateVehicleRequest>> plateViolations(String raw) {
        return validator.validateProperty(new CreateVehicleRequest(raw, null), "licensePlate");
    }
}
