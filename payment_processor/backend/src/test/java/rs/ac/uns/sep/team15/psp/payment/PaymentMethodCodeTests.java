package rs.ac.uns.sep.team15.psp.payment;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentMethodCodeTests {

    @Test
    void acceptsFutureCodesAndKeepsStringJsonAndDatabaseRepresentations() throws Exception {
        PaymentMethodCode code = PaymentMethodCode.of("CRYPTO");
        PaymentMethodCodeJpaConverter converter = new PaymentMethodCodeJpaConverter();
        ObjectMapper objectMapper = new ObjectMapper();

        assertThat(code.value()).isEqualTo("CRYPTO");
        assertThat(converter.convertToDatabaseColumn(code)).isEqualTo("CRYPTO");
        assertThat(converter.convertToEntityAttribute("CRYPTO")).isEqualTo(code);
        assertThat(objectMapper.writeValueAsString(code)).isEqualTo("\"CRYPTO\"");
        assertThat(objectMapper.readValue("\"CRYPTO\"", PaymentMethodCode.class)).isEqualTo(code);
    }

    @Test
    void rejectsCodesThatCannotFitTheDatabaseContract() {
        assertThatThrownBy(() -> PaymentMethodCode.of("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PaymentMethodCode.of("crypto")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PaymentMethodCode.of("CRYPTO-COIN")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PaymentMethodCode.of("ABCDEFGHIJKLMNOPQ"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PaymentMethodCode.of(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
