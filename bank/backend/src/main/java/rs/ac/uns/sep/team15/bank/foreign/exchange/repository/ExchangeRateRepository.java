package rs.ac.uns.sep.team15.bank.foreign.exchange.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.ac.uns.sep.team15.bank.foreign.exchange.model.ExchangeRate;

public interface ExchangeRateRepository extends JpaRepository<ExchangeRate, UUID> {

    Optional<ExchangeRate> findFirstByCurrencyCodeOrderByFetchedAtDesc(String currencyCode);
}
