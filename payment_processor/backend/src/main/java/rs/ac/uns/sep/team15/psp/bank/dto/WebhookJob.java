package rs.ac.uns.sep.team15.psp.bank.dto;

import java.util.UUID;

/** What the worker needs to deliver one claimed event. */
public record WebhookJob(UUID eventId, UUID merchantId, String payload) {}