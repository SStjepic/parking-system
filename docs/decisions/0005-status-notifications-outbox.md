# 0005: Status notifications use a retrying outbox

- **Status:** Accepted
- **Date:** 2026-11-29
- **Author:** team
- **Affects:** PSP, parking system

## Context

The PSP notifies merchants asynchronously. Merchants can be slow or down (performance scenario 3, special cases 2 and 5). A notification must neither be lost nor block other clients.

## Decision

- When a transaction reaches a final status, the PSP writes a `CallbackDelivery` row in the same DB transaction as the status change.
- A background sender delivers pending rows with retries (`attempts`, `nextAttemptAt`) and marks them `DELIVERED` or `FAILED`. Each row has a unique `eventId`.
- The merchant processes webhooks idempotently, so duplicate deliveries have no effect.

## Alternatives considered

- Calling the merchant synchronously inside the status update: a slow or down merchant would block payment processing, and a failed call would lose the notification.

## Consequences

Merchants must also be able to query status themselves (contract still open, see [open questions](../open-questions.md)). Delivery must be isolated per client, so one slow client doesn't delay others.
