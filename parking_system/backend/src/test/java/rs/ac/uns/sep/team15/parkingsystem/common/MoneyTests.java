package rs.ac.uns.sep.team15.parkingsystem.common;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyTests {

    @Test
    void rejectsScaleAboveCurrencyDigits() {
        assertThatThrownBy(() -> new Money(new BigDecimal("1.234"), "RSD"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Money(new BigDecimal("1.5"), "JPY"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void normalizesLowerScale() {
        Money money = new Money(new BigDecimal("100"), "RSD");
        assertThat(money.amount()).isEqualTo(new BigDecimal("100.00"));
        assertThat(money.amount().scale()).isEqualTo(2);
        assertThat(money).isEqualTo(new Money(new BigDecimal("100.00"), "RSD"));
        assertThat(new Money(new BigDecimal("500"), "JPY").amount().scale()).isZero();
    }

    @Test
    void rejectsUnknownCurrency() {
        assertThatThrownBy(() -> new Money(BigDecimal.ONE, "ABC")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Money(BigDecimal.ONE, "rsd")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Money(BigDecimal.ONE, "XXX")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNulls() {
        assertThatThrownBy(() -> new Money(null, "RSD")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Money(BigDecimal.ONE, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void timesMultipliesExactly() {
        Money price = new Money(new BigDecimal("99.99"), "RSD").times(12);
        assertThat(price).isEqualTo(new Money(new BigDecimal("1199.88"), "RSD"));
        assertThat(price.amount().scale()).isEqualTo(2);
    }
}
