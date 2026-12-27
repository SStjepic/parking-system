package rs.ac.uns.sep.team15.psp.transactions.service;

import rs.ac.uns.sep.team15.psp.transactions.model.PspTransaction;

record InitializationResult(PspTransaction transaction, boolean created) {}