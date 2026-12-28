# 0010: Parking session and order lifecycle

- **Status:** Accepted. Refined by [ADR 0028](0028-parking-payment-confirmation.md) (mismatch, overlap, paid time) and [ADR 0029](0029-extension-paid-before-expiry.md) (late extension confirmation).
- **Date:** 2026-11-30
- **Author:** student 3
- **Affects:** parking system

## Context

[ADR 0002](0002-parking-order-per-transaction.md) splits a purchase (`ParkingOrder`) from the parking time it buys (`ParkingSession`) but leaves the status values open. The sequence diagrams and the data model disagree on names, the PSP can report `ERROR` and `EXPIRED`, and nothing defines what happens to payments that are never finished (special case 3) or how a session expires. Special case 7 requires a trail of every status change.

## Decision

### Order statuses

| Status | Meaning |
| --- | --- |
| `CREATED` | Saved, the PSP hasn't acknowledged the transaction yet. The user has no payment URL, so it can't have been paid. |
| `PENDING_PAYMENT` | The PSP returned a `pspTransactionId`. The user is paying. |
| `PAID` | A verified success webhook (or status query) arrived. |
| `FAILED` | The PSP reported `FAILED`, `ERROR` or `EXPIRED`. |
| `CANCELLED` | `CREATED` for longer than the order TTL (15 min). |
| `REFUND_PENDING` | Money was received but can't buy anything (see below). |
| `REFUNDED` | Refund confirmed. Terminal. |

Transitions:

```
CREATED ──PSP ack──► PENDING_PAYMENT
CREATED | PENDING_PAYMENT ──success──► PAID ──can't activate/extend──► REFUND_PENDING ──► REFUNDED
CREATED | PENDING_PAYMENT ──failure──► FAILED
CREATED ──TTL──► CANCELLED
FAILED | CANCELLED ──success──► REFUND_PENDING
```

- A success for an order that is already `PAID` is a duplicate and has no effect.
- A success for a `FAILED` or `CANCELLED` order goes to `REFUND_PENDING`, never to `PAID`. Received money is always either used or refunded. That's why those two states aren't final.
- A failure for an order that is already in any state other than `CREATED` or `PENDING_PAYMENT` is ignored and logged.

### Session statuses

```
PENDING_PAYMENT ──INITIAL order PAID──► ACTIVE ──endTime passes──► EXPIRED
PENDING_PAYMENT ──INITIAL order FAILED / CANCELLED──► CANCELLED
EXPIRED ──extension PAID before old endTime (ADR 0029)──► ACTIVE
```

- `CANCELLED` is terminal. `EXPIRED` can return to `ACTIVE` only for the paid-before-expiry extension case in [ADR 0029](0029-extension-paid-before-expiry.md).
- On activation, `startTime` is the PSP's reported success time (from the signed webhook or status query), clamped to `[order createdAt, time received]`. `endTime = startTime + durationMin`. A webhook delivered late by PSP retries doesn't shift the paid time. If the paid time has already passed when the success arrives, the session goes straight to `EXPIRED` and the history records both changes.
- A `PAID` initial order whose session can't become `ACTIVE` goes to `REFUND_PENDING`. That happens when the session was already cancelled, or when the vehicle has an overlapping active session.
- An `EXTENSION` order moves `endTime` only when it becomes `PAID`. Per [ADR 0029](0029-extension-paid-before-expiry.md), a payment made before the old `endTime` can reopen an `EXPIRED` session after overlap checks; payment made too late or an overlap requires a full refund (special case 7, student 2).

### Time decides whether a session is active

- A session is active only when `status = ACTIVE` and `endTime > now`. Every business decision uses this, never `status` alone: overlap checks, extension checks, the late-extension refund rule.
- A scheduled job (every minute) writes `ACTIVE → EXPIRED` with a conditional update (`WHERE status = 'ACTIVE' AND end_time <= :now`). The `StatusHistory` row has `changedAt = endTime`, the real moment of expiry, not the time the job ran.

### Abandoned payments (special case 3)

- A scheduled job moves `CREATED` orders older than the TTL to `CANCELLED`, and their sessions to `CANCELLED`, with a conditional update.
- `PENDING_PAYMENT` orders have no parking-side timeout. Parking waits for the PSP's final webhook (assumed: the PSP expires its own transactions and always sends a final status) or the status query (special case 5). Parking never decides by itself that a payment the user may have made has failed.

### Overlapping sessions

- A vehicle can't have two overlapping active sessions. Starting a new session is rejected while the vehicle has an active one. The user should extend it instead.
- Sessions that are still `PENDING_PAYMENT` don't block a new checkout, so a retry after an abandoned payment always works. If two of them get paid, the second activation finds the overlap and its order goes to `REFUND_PENDING`.
- Checkout and activation lock the vehicle row (`SELECT ... FOR UPDATE`), so two concurrent activations of one vehicle are serialized.

### Concurrency and audit

- `ParkingSession` and `ParkingOrder` have a `@Version` column. All status changes use conditional updates or optimistic locking, so a duplicate webhook and the expiry job can't both win.
- Every status change of a session or order writes one `StatusHistory` row (old status, new status, reason) in the same DB transaction.

## Alternatives considered

- Deriving `EXPIRED` instead of storing it: the DB shows `ACTIVE` for ended sessions, every query needs the time condition, and the expiry leaves no history entry.
- Writing `EXPIRED` lazily when a session is read: whether expiry gets recorded, and its timestamp, depend on someone looking.
- A parking-side timeout for `PENDING_PAYMENT`: it can cancel an order the user actually paid, which forces a refund. Stripe works the same way: the PSP expires the checkout and tells the merchant.
- `startTime` = time the webhook was received: PSP retries after a parking outage would start the paid time late, and the user would be unprotected in between.
- Blocking new checkouts while the vehicle has a pending session: it blocks a legitimate retry after an abandoned payment until the TTL job runs.

## Consequences

- The data model diagram must be updated: `OrderStatus` values, and `version`, `updatedAt` and `paidAt` on `ParkingOrder`.
- The webhook payload must carry the PSP's success time (assumed in the [feature doc](../features/parking-sessions.md)).
- Refund execution uses the PSP's idempotent full-refund contract. Only a signed `REFUND/REFUNDED` webhook moves `REFUND_PENDING` to `REFUNDED`; a definitive bank reversal rejection leaves the order `REFUND_PENDING` for manual review.
- Tests: every allowed and rejected transition, duplicate and out-of-order webhooks, success after cancellation, late activation, the TTL and expiry jobs with a fixed `Clock`, and concurrent activations of one vehicle.
