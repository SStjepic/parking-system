# Parking sessions

- **Owner:** student 3
- **Systems:** parking system (backend, frontend)
- **Status:** Planned
- **Spec:** "Parking sistem" (user features, zone rules, payment via PSP), "Kontrolne tačke" KT1: implementation of the parking system and session activation

## Scope

In (KT1):

- Registration, login, logout
- Vehicles: add, list, delete
- Zones and tariffs: list with prices and rules (seed data, read-only)
- Price quote, then checkout (creates the session and order and initializes the PSP transaction)
- Webhook handling: activate the session or fail the order
- Active sessions with time left, and parking and payment history
- Background jobs: cancel abandoned `CREATED` orders, expire sessions

Out:

- Extension and expiry notifications (student 2, KO). The rules they must follow are in [ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md) and [ADR 0011](../decisions/0011-parking-pricing.md).
- Refund execution and the status query: they need PSP contracts. Orders stop in `REFUND_PENDING` until then.
- Zone and tariff administration (seed data only).
- MFA and email verification (not required for parking users).

## Flow

Follows the sequence diagrams (steps "Zona, vozilo, trajanje" to the success or failure redirect), with these additions:

1. The user opens checkout and the frontend generates an idempotency key ([ADR 0009](../decisions/0009-checkout-idempotency-key.md)). The user picks a zone, vehicle and hours, and sees the quoted price.
2. `Pay` sends the zone, vehicle, hours, the shown amount and the key. The server validates the rules, recomputes the price (409 if it changed), locks the vehicle row, rejects an overlapping active session, and saves the session (`PENDING_PAYMENT`) and the order (`CREATED`). It commits.
3. The server calls PSP init outside the DB transaction.
   - Success: the order becomes `PENDING_PAYMENT` and the server returns the `paymentUrl`.
   - PSP down or timeout: the server returns 503. Retrying with the same key reuses the order.
4. The webhook (or later, the status query) drives the order and session state ([ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md)). The success and failure pages only show the current state.

## Rules and validation

- Statuses, activation, expiry, abandoned payments, overlap: [ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md)
- Pricing, durations, charging hours, price shown = price charged: [ADR 0011](../decisions/0011-parking-pricing.md)
- Time types and zone: [ADR 0012](../decisions/0012-time-handling.md)
- Double-click and retries: [ADR 0009](../decisions/0009-checkout-idempotency-key.md)
- Authentication: browser session ([ADR 0013](../decisions/0013-authentication-by-client-type.md), still `Proposed` team-wide, adopted here)
- Spec rule "dozvoljeni vremenski intervali" is read as the duration step, i.e. whole hours. Pending confirmation ([open questions](../open-questions.md)).

### Vehicles

- The license plate is normalized (uppercase, spaces and dashes removed), then validated loosely: `^[A-Z0-9ČĆŽŠĐ]{2,10}$`. Foreign, diplomatic and temporary plates must work, so the Serbian structure isn't enforced.
- `UNIQUE (user_id, license_plate)` on the normalized value.
- Delete is a soft delete (Hibernate `@SoftDelete`), allowed at any time, including during an active session. Sessions keep pointing at the row.
- Re-adding a deleted plate restores the soft-deleted row instead of inserting a new one. This avoids the unique constraint violation, keeps the vehicle's history linked, and stops delete + re-add from getting around the overlap rule. To verify with tests: a session's `@ManyToOne` vehicle still loads when the vehicle is soft-deleted, and how the hidden row gets restored (probably a native update).
- shortcut: overlap is checked per vehicle row (per user), not per plate across users. Two accounts holding the same plate could both park it. Upgrade if it matters.

### Data model changes against the diagram

| Entity | Change |
| --- | --- |
| `ParkingZone` | Remove `currency`. `minDurationMin`/`maxDurationMin` are multiples of 60. |
| `Tariff` | `pricePerHour` + `currency` form a `Money` embeddable |
| `ParkingOrder` | Add `userId` and `idempotencyKey` (`UNIQUE (user_id, idempotency_key)`), `version`, `merchantTimestamp`, `updatedAt`, `paidAt`. `amount` + `currency` form a `Money` embeddable. `OrderStatus` adds `PENDING_PAYMENT` and `CANCELLED`. |
| `ParkingSession` | Unchanged (`startTime`/`endTime` stay null until activation) |
| `Vehicle` | `deleted` is managed by `@SoftDelete` |

The diagram still needs re-exporting with these changes.

### Seed data

3–4 zones in a Flyway migration that together exercise the rules, e.g.:

| Zone | Type | Hours | Charging | Extensions | Tariffs |
| --- | --- | --- | --- | --- | --- |
| Red | `ZONE` | 1 | Mon–Sat 07–21 | not allowed | one rate |
| Yellow | `ZONE` | 1–2 | Mon–Sat 07–21 | max 1 | one rate |
| Green | `ZONE` | 1–3 | Mon–Sat 07–21 | max 2 | cheaper from 18:00 (tariff boundary) |
| Garage | `LOCATION` | 1–12 | daily 06–23 | max 3 | weekday and weekend rates |

Prices are in RSD. Tariff windows of one zone don't overlap.

## Assumed PSP contract

The real contract (`docs/api/parking-psp.md`) is deferred. Parking implements against these assumptions and adapts when the contract is agreed:

| Call | Assumption |
| --- | --- |
| Init | `POST {PSP_BASE_URL}/api/transactions` with the API key in a header. Body: `merchantOrderId`, `amount`, `currency`, `merchantTimestamp`. Response: `pspTransactionId`, `paymentUrl`. Idempotent on `merchantOrderId` ([ADR 0003](../decisions/0003-idempotent-transaction-init.md)). The PSP stores the success, failed and error URLs per merchant. |
| Webhook | `POST /api/payments/webhook`, HMAC-SHA256 signature over timestamp + body with a per-merchant secret, stale timestamps rejected. Body: `eventId`, `merchantOrderId`, `pspTransactionId`, `globalTransactionId`, `status` (`SUCCESS`, `FAILED`, `ERROR`, `EXPIRED`), `amount`, `currency`, `occurredAt`. Any 2xx means received, including duplicates. |
| Guarantees | The PSP expires its own transactions and always sends a final status for every transaction it created, retrying until it's delivered ([ADR 0005](../decisions/0005-status-notifications-outbox.md)). |
| Later | Status query (special case 5) and refund request |

## Edge cases and special cases

| Case | Handling |
| --- | --- |
| 1. Amount change during payment | Price recomputed on checkout, 409 if it differs from the shown amount. The amount is fixed per order. Webhook amount and currency are checked against the order. |
| 2. A service is unavailable | PSP down at init: 503 and a retry with the same key. Parking down during a webhook: the PSP retries. Activation uses the PSP's success time. |
| 3. User abandons payment | `CREATED` orders cancelled after the TTL. `PENDING_PAYMENT` waits for the PSP's final status. |
| 4. Double payment | Idempotency key per checkout ([ADR 0009](../decisions/0009-checkout-idempotency-key.md)). Overlap check at activation, with refund. |
| 5. Delayed confirmation | Webhook retries now, status query once its contract exists |
| 6. Concurrent extension | Student 2: `@Version` on the session |
| 7. Expiry during extension payment | Student 2: rule in [ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md) (confirmed after `endTime` means refund) |
| 8. Concurrent payments on one account | Bank side, not parking |

## Security

- No card data passes through parking.
- Every vehicle, session and order lookup is scoped to the logged-in user (IDOR).
- The price is computed on the server only.
- Webhooks: signature check (constant time), stale timestamps rejected, idempotent on `eventId` / `merchantOrderId`, and amount and currency checked against the order.
- Never logged: passwords, the API key, the webhook secret, full webhook bodies.
- Audited: logins, failed logins, and every session and order status change (`StatusHistory`).
- PCI DSS controls are listed in `docs/security/pci-dss.md` as they are implemented.

## Configuration

Planned env vars (none exist yet):

| Var | Default | Notes |
| --- | --- | --- |
| `PSP_BASE_URL` | `http://payment-processor-backend:8083` | |
| `PSP_API_KEY` | none | Secret. Issued by the PSP. |
| `PSP_WEBHOOK_SECRET` | none | Secret. Shared with the PSP. |

## Tests

Planned:

- Unit tests for pricing (tariff at start, charging hours, missing or overlapping tariffs, DST date), plate normalization and the status state machines
- MockMvc tests for auth, ownership (another user's IDs return 404), checkout (409 price change, 503 when the PSP is down, idempotent retries), webhook (bad signature, wrong amount, duplicates, success after cancellation) and the jobs with a fixed `Clock`
- PSP calls stubbed at the HTTP boundary
