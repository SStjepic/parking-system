# 0009: Parking checkout uses a client idempotency key

- **Status:** Accepted
- **Date:** 2026-11-29
- **Author:** student 3
- **Affects:** parking system (backend, frontend)

## Context

Special case 4 (double payment): a user can double-click "Pay", or retry after a failed or slow response. Each request to start a session creates a `ParkingOrder` with a new `merchantOrderId`. [ADR 0003](0003-idempotent-transaction-init.md) only deduplicates on the PSP side, per `merchantOrderId`, so two parking orders would become two PSP transactions and the user could pay twice.

Retries are also needed when the PSP is down or times out. The order is committed before the PSP init call, so a timeout leaves it unclear whether the PSP created the transaction.

## Decision

- When the checkout screen opens, the frontend generates a UUID idempotency key and sends it with every "Pay" request for that checkout, including retries. A changed zone, vehicle or duration is a new checkout and gets a new key.
- `ParkingOrder` stores the key with a DB constraint `UNIQUE (user_id, idempotency_key)`. The key is scoped per user, so users can't collide with or probe each other's keys. Request validation requires the key to be a UUID.
- The first request inserts the session and order in one DB transaction and commits. It then calls PSP init outside any DB transaction.
- A repeated request (the insert hits the unique constraint) loads the existing order of the same user. It calls PSP init again with the stored `merchantOrderId` and the stored amount and currency, without recomputing the price. The PSP returns the same transaction (ADR 0003), so both requests get the same `paymentUrl`. This also covers a second request that arrives while the first is still waiting on the PSP.
- A repeated key with a different zone, vehicle or duration is rejected with 409, never served from the old order.
- A repeated key for an order that is no longer open (paid, failed, cancelled) returns that order's current state and doesn't call the PSP.
- If the PSP is unreachable or times out, the order stays `CREATED` and the client gets a 503. "Try again" resends the same key.
- The frontend also disables the button after the first click. This is UX only, not the protection.

## Alternatives considered

- At most one open session per vehicle: this blocks a legitimate retry after an abandoned payment until the cleanup job runs, and H2 has no partial unique indexes to enforce it in the schema. Whether a vehicle may have overlapping sessions is a separate business rule, decided on its own.
- A separate retry endpoint per order (`POST /orders/{id}/payment`): not needed, because resending the key does the same thing for both double-clicks and retries.
- Frontend-only deduplication: retries, parallel tabs and direct API calls bypass it.

## Consequences

- Needs a new `ConflictException` (409) and a `ServiceUnavailableException` (503) in `common/exception`.
- The order needs an `idempotency_key` column and `user_id` (or a way to enforce the constraint per user) in the migration.
- Tests: concurrent requests with one key create one order, the same key with different parameters gets 409, a PSP timeout followed by a retry reuses the `merchantOrderId`, and one user's key never returns another user's order.
- Orders left in `CREATED` are cancelled by the abandoned-order timeout job ([ADR 0010](0010-parking-session-and-order-lifecycle.md)).
