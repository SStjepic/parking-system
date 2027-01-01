package rs.ac.uns.sep.team15.psp.webhook.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Body of the PSP -> Parking webhook. Every field is always present: the contract requires
 * "paymentMethod" and "globalTransactionId" to be explicit nulls when they have no value.
 * Amount and time are strings so the signed bytes never depend on serializer settings.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record MerchantWebhookPayload(
        String eventId,
        String type,
        String merchantOrderId,
        String pspTransactionId,
        String status,
        String amount,
        String currency,
        String occurredAt,
        String paymentMethod,
        String globalTransactionId) {}