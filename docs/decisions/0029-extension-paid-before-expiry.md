# 0029: Extension paid before expiry reopens an expired session

- **Status:** Proposed (decided by student 3; student 2 confirms before implementing F7)
- **Date:** 2026-12-06
- **Author:** student 3
- **Affects:** parking system (refines [ADR 0010](0010-parking-session-and-order-lifecycle.md); extension F7, notifications F8, the session expiry job)

## Context

Spec special case 7 ("Istek parkinga tokom plaćanja produženja"): the rule for parking that expires while an extension is being paid must be clearly defined, and every status change must be traceable.

[ADR 0010](0010-parking-session-and-order-lifecycle.md) has two rules that contradict each other in one case:

- An `EXTENSION` order extends the session if it was confirmed before the current `endTime`. Otherwise it goes to `REFUND_PENDING`. "Confirmed" means the order's `paidAt` ([ADR 0028](0028-parking-payment-confirmation.md) decision 3: the PSP's success time, clamped to `[order createdAt, time received]`).
- `EXPIRED` is terminal: a session never goes back to `ACTIVE`.

A scheduled job sets `ACTIVE → EXPIRED` once `endTime` has passed (ADR 0010 § Time decides; it runs every minute, with `changed_at = endTime`). So an extension can be paid in time (`paidAt < endTime`) and still be processed after the job has set the session to `EXPIRED`:

- **Delayed webhook:** the user pays at 9:59 for a session ending at 10:00. The webhook arrives at 10:03 because the PSP retried, or parking was briefly down (special case 5). Every attempt after that finds the session `EXPIRED`. No race is needed for this.
- **Race:** the webhook and the job handle the same session at the same moment. The session has a `@Version` column, so whichever commits second fails. If the job commits first, the webhook finds `EXPIRED` when it runs again.

The first rule says extend, the second says it can't. Refusing punishes a user who paid in time.

## Decision

1. **The rule for an `EXTENSION` order that becomes `PAID`:** if `paidAt < endTime`, extend, whether the session is `ACTIVE` or `EXPIRED`. Otherwise `REFUND_PENDING` (special case 7, unchanged).
2. **Reopening:** extending an `EXPIRED` session moves it `EXPIRED → ACTIVE`. The new transition is allowed only through the extension method (e.g. `ParkingSession.extend(...)`). `activate` keeps requiring `PENDING_PAYMENT`, and no other method may reopen a session. `CANCELLED` stays terminal: a cancelled session never held paid time, and late money for it is refunded (ADR 0010).
3. **Overlap first:** before reopening, the extended interval `[oldEnd, oldEnd + duration)` is checked with the ADR 0028 overlap rule, excluding the session itself, under the vehicle's row lock. The vehicle may have started a new session in the gap, because checkout allows one once the old session has ended. If it overlaps: `PAID → REFUND_PENDING` with reason `OVERLAP`, and the session stays `EXPIRED`.
4. **New end already in the past** (`oldEnd + duration <= now`): reopen and expire again in the same transaction, as [ADR 0028](0028-parking-payment-confirmation.md) decision 4 does for activation. Both history rows get `changed_at` = the time received, and the second has reason `PAID_TIME_ENDED`. The trail then shows that the paid time was granted, and the session ends up `EXPIRED` with the correct `endTime`.
5. **History:** a reopen writes `EXPIRED → ACTIVE` with a reason naming the extension order. The earlier `ACTIVE → EXPIRED` row stays: history is append-only. The next expiry writes another `ACTIVE → EXPIRED` row with `changed_at` = the new `endTime`.
6. **Retry in-process:** the webhook service runs its transaction again (a few attempts) on an optimistic-lock conflict, instead of answering 500 and waiting for the PSP to retry. Running it again is safe, because the `webhook_events` insert rolls back along with the rest of the transaction. Today the webhook and the jobs never write the same session, so the retry comes with F7, the first code that can conflict.
7. **Notifications (F8):** a reopen counts as an extension: the expiry notification is scheduled again for the new `endTime`.
8. **The expiry job doesn't change.** It keeps expiring every `ACTIVE` session with `endTime <= now`, whether or not an extension is open.

## Alternatives considered

- **Refund every extension processed after expiry.** `EXPIRED` stays terminal and nothing else changes. But it breaks ADR 0010's "confirmed before `endTime` → extend": the user paid in time, the money goes back, and they may be fined for the gap.
- **The expiry job skips sessions with an open `EXTENSION` order** (`CREATED` or `PENDING_PAYMENT`). Both ADR 0010 rules then hold. But:
  - The job has to know about extension orders.
  - The stored status can stay `ACTIVE` for up to the PSP's payment deadline after `endTime`.
  - An extension order being inserted (not yet committed) while the job checks is missed, so F7's extension checkout would also have to lock the session or force a version bump.

  It takes two cooperating mechanisms instead of one rule.
- **Keep `EXPIRED` terminal because the state machine says so.** That rule protects no decision. Every business check uses `status = ACTIVE AND end_time > now` (ADR 0010 § Time decides), and the overlap rule treats `ACTIVE` and `EXPIRED` the same. `EXPIRED` only records that `end_time` passed. When a paid extension moves `end_time`, that record was premature.

## Consequences

- When student 2 confirms, this ADR becomes `Accepted` and ADR 0010 gets a "Refined by [ADR 0029]" line under its status (a pointer only, no rewrite, as for ADR 0028).
- `SessionStatus` allows `EXPIRED → ACTIVE`. `SessionStatusTests` and `ParkingSessionTests` change, and the method guard of decision 2 gets its own tests.
- F7 tests:
  - An extension paid before `endTime` and delivered after the job expired the session → reopened.
  - The same, with another session of the vehicle in the gap → `REFUND_PENDING`.
  - Paid after `endTime` → `REFUND_PENDING`.
  - The webhook and the expiry job concurrently on one session → extended exactly once, whichever commits first.
  - The extended end already in the past (decision 4): `EXPIRED → ACTIVE → EXPIRED`, `endTime` moved.
- The sequence diagram for special case 7 (open question in `docs/open-questions.md`) shows the reopen path.
- Users can see a session go from history back to active. The UI already derives "active" from `endTime`, so no UI rule changes.
- The user may have been fined between `oldEnd` and the reopen. That's outside the system, but worth a sentence when this is presented.
