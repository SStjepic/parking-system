# 0003: Idempotent transaction initialization

- **Status:** Accepted
- **Date:** 2026-11-29
- **Author:** team
- **Affects:** PSP, parking system

## Context

Special case 4 (double payment): a user can double-click "pay", and the merchant can retry init after a timeout.

## Decision

- `Transaction` has a unique constraint on `(clientId, merchantOrderId)`. Repeating an init for the same order returns the existing transaction instead of creating a new one.
- The amount and currency are fixed when the transaction is created. A repeated init with a different amount or currency is rejected.
- The parking system generates one `merchantOrderId` per order and reuses it for retries.

## Alternatives considered

- Deduplicating only in the frontend (disabling the button): this is not enough on its own, because retries and parallel requests bypass it.

## Consequences

The PSP must handle the unique-constraint violation of two concurrent inits by returning the winner's transaction.
