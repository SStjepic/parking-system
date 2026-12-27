package rs.ac.uns.sep.team15.psp.transactions.service;

import rs.ac.uns.sep.team15.psp.transactions.dto.InitTransactionResponse;

/** created = true means HTTP 201, false means an idempotent replay (HTTP 200). */
public record InitTransactionOutcome(InitTransactionResponse response, boolean created) {}