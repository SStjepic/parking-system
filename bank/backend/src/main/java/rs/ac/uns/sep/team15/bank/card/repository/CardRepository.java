package rs.ac.uns.sep.team15.bank.card.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import rs.ac.uns.sep.team15.bank.card.model.Card;

public interface CardRepository extends JpaRepository<Card, UUID> {

    Optional<Card> findByPanHash(String panHash);

    boolean existsByPanHash(String panHash);

    boolean existsByIssuanceRequestId(UUID issuanceRequestId);

    List<Card> findByAccountId(UUID accountId);
}