package rs.ac.uns.sep.team15.bank.foreign.exchange.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "exchange_rate")
@Getter @Setter @NoArgsConstructor
public class ExchangeRate {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Column(name = "buy_rate", precision = 19, scale = 8)
    private BigDecimal buyRate;

    @Column(name = "middle_rate", precision = 19, scale = 8)
    private BigDecimal middleRate;

    @Column(name = "sell_rate", precision = 19, scale = 8)
    private BigDecimal sellRate;

    @Column(nullable = false, length = 64)
    private String source;

    @Column(name = "valid_for_date", nullable = false)
    private LocalDate validForDate;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;
}