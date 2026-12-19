package rs.ac.uns.sep.team15.psp.transactions.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatusHistory;

public interface TransactionStatusHistoryRepository extends JpaRepository<TransactionStatusHistory, UUID> {}