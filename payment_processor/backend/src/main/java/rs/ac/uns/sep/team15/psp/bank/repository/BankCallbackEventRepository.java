package rs.ac.uns.sep.team15.psp.bank.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.sep.team15.psp.bank.model.BankCallbackEvent;

public interface BankCallbackEventRepository extends JpaRepository<BankCallbackEvent, String> {}