# 0002: One parking order per PSP transaction; sessions activate only on confirmed payment

- **Status:** Accepted
- **Date:** 2026-11-29
- **Author:** team
- **Affects:** parking system

## Context

The spec says: an unsuccessful or unfinished payment must not activate a session. An extension is a new purchase and transaction, linked to the existing session. If a payment succeeds but activation or extension fails, the user must be refunded.

## Decision

- A `ParkingOrder` is one purchase (`INITIAL` or `EXTENSION`) and maps to exactly one PSP transaction through a unique `merchantOrderId`.
- A `ParkingSession` has one or more orders. It is created as `PENDING_PAYMENT` and becomes `ACTIVE` only when its `INITIAL` order becomes `PAID`. An `EXTENSION` order moves `endTime` only when it becomes `PAID`.
- `ParkingSession.version` (optimistic locking) serializes concurrent extensions.
- If an extension is confirmed after `endTime` has passed, the order goes to refund instead of extending the expired session.
- `StatusHistory` records every session and order status change.

## Alternatives considered

- Updating one order per session in place for extensions: this loses the link between each payment and what it bought, and breaks refunds.

## Consequences

The exact `OrderStatus` values are still open (see [open questions](../open-questions.md)). The late-extension rule needs a sequence diagram (student 2).
