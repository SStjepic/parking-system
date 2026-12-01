package rs.ac.uns.sep.team15.bank.card;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CardRepository extends JpaRepository<Card, UUID> {

    Optional<Card> findByPanHash(String panHash);

    boolean existsByPanHash(String panHash);

    List<Card> findByAccountId(UUID accountId);
}