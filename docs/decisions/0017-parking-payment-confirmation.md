# 0017: Parking payment confirmation: mismatches, overlap and paid time

- **Status:** Accepted
- **Date:** 2026-12-06
- **Author:** student 3
- **Affects:** parking system (refines [ADR 0010](0010-parking-session-and-order-lifecycle.md))

## Context

[ADR 0010](0010-parking-session-and-order-lifecycle.md) defines the order and session statuses, but leaves four cases of the payment webhook ([PSP → Parking](../api/psp-parking.md)) open:

- **Mismatch.** For a `SUCCESS` whose amount, currency or `pspTransactionId` doesn't match the stored order, the sequence diagram (step 40) says "status ERROR, alarm". ADR 0010 has no `ERROR` order status, and the contract only fixes the response (200, recorded, alarm).
- **Overlap.** ADR 0010 sends a payment to refund when the vehicle has an "overlapping active session", without defining it. Read literally ("another `ACTIVE` session that ends after the new start", meta plan AC5.13), it refunds a late webhook whose paid time ended before the other session started, and it misses an overlap with a session that already expired.
- **`paidAt`.** The order has no defined "paid at" time yet. F7 (special case 7: an extension confirmed after the session ended) needs one.
- **Paid time already over.** ADR 0010 says a session whose paid time ended before the webhook arrived goes straight to `EXPIRED`, but not what time its history rows get.
- **`globalTransactionId`.** The spec allows parking to store the bank's `GLOBAL_TRANSACTION_ID` "if needed", as a key for asking the PSP about the transaction. The meta plan planned to store it.

## Decision

1. **Mismatch on a signed `SUCCESS`** (amount, currency, or a stored `pspTransactionId` that differs; a missing stored one isn't a mismatch, see the contract):
   - Open order (`CREATED`, `PENDING_PAYMENT`): `→ PAID → REFUND_PENDING`, the second row with reason `AMOUNT_MISMATCH` or `TRANSACTION_MISMATCH`. `paidAt` is set. The session goes `PENDING_PAYMENT → CANCELLED`. ERROR log (the alarm).
   - `FAILED` or `CANCELLED` order: `→ REFUND_PENDING` as for any late payment. The reason names the mismatch.
   - `PAID` or later: no change, ERROR log.
   - A mismatch on a failure event (`FAILED`, `ERROR`, `EXPIRED`) is ignored, with an ERROR log.
   - The webhook always answers 200, and the event is stored in `webhook_events`.
2. **Overlap:** another session of the same vehicle with status `ACTIVE` or `EXPIRED` and `start_time < newEnd AND end_time > newStart`. Intervals are half-open, so back-to-back sessions don't overlap. `PENDING_PAYMENT` and `CANCELLED` sessions have no times and never count. On overlap: order `PAID → REFUND_PENDING` (reason `OVERLAP`), session `PENDING_PAYMENT → CANCELLED`. The check runs under the vehicle's row lock (lock order: order, then vehicle), so two activations of one vehicle can't both pass.
3. **Paid time:** `paidAt = clamp(occurredAt, order.createdAt, receivedAt)` for every order type. For an initial order, `startTime = paidAt` and `endTime = startTime + durationMin`. F7's "confirmed before `endTime`" rule compares the same `paidAt`.
4. **Already over on arrival** (`endTime <= receivedAt`): `PENDING_PAYMENT → ACTIVE` and `ACTIVE → EXPIRED` in one transaction. Both history rows get `changed_at = receivedAt`, the moment parking learned about it (reason `PAID_TIME_ENDED` on the second). Using `endTime` would sort the expiry before the activation.
5. **`globalTransactionId` isn't stored.** Nothing in parking needs it: the status query and refunds (F9) go by `merchantOrderId` and `pspTransactionId`, and it is `null` for PayPal and crypto. The webhook still validates its length. Parking's reference for a payment is `pspTransactionId`; the PSP links it to the bank's ID.

## Alternatives considered

- **Mismatch: leave the order as it is and only raise an alarm.** Money may have moved, and the order would stay open until the TTL cancels it. That breaks ADR 0010's "received money is always used or refunded".
- **Mismatch: a new `ERROR` order status, as in the diagram.** It adds a state that means "refund needed", which `REFUND_PENDING` already says, and one more state for F9 to handle.
- **Overlap: "another `ACTIVE` session with `end_time` after the new start" (AC5.13).** It refunds the wrong payments and misses `EXPIRED` sessions (see Context).
- **Store `globalTransactionId` for support lookups.** Speculative, and the PSP can answer the same lookup from `pspTransactionId`.
- **`paidAt = receivedAt`.** PSP retries would shift the paid time, which ADR 0010 already rejected for `startTime`.

## Consequences

- Refunds (F9) also cover mismatches and overlaps. Orders stop in `REFUND_PENDING` until then.
- F7 uses `paidAt` for special case 7.
- The sequence diagram's step 40 should be updated to "`REFUND_PENDING`, alarm" (the drawio source isn't in the repo, so only the PNG exists here).
- Rows written in one transaction can share `changed_at` (decision 4, and `PAID` then `REFUND_PENDING`). Their order follows from the `old_status → new_status` chain, not from the timestamp. F6's history view must order them that way.
- Tests: `WebhookControllerTests#amountMismatchRefunds`, `#currencyMismatchRefunds`, `#transactionMismatchRefunds`, `#mismatchedFailureIsIgnored`, `#overlappingActivationRefunds`, `#nonOverlappingLateActivationSucceeds`, `#overlapWithExpiredSessionRefunds`, `#successAfterPaidTimeEndedExpires`, `ParkingSessionRepositoryTests`, `PaymentConcurrencyTests#concurrentActivationsOfOneVehicleActivateOne`.
