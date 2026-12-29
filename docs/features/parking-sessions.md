# Parking sessions

- **Owner:** student 3 (KT1); student 2 (KO extension and expiry reminders)
- **Systems:** parking system (backend, frontend)
- **Status:** Done for KT1 and KO (F1–F8)
- **Spec:** "Parking sistem" (user features, zone rules, payment via PSP), "Kontrolne tačke" KT1: implementation of the parking system and session activation

## Scope

In KT1:

- Registration, login, logout
- Vehicles: add, list, delete
- Zones and tariffs: list with prices and rules (seed data, read-only)
- Price quote, then checkout (creates the session and order and initializes the PSP transaction)
- Webhook handling: activate the session or fail the order
- Active sessions with time left, and parking and payment history
- Background jobs: cancel abandoned `CREATED` orders, expire sessions

In KO (student 2):

- Extension checkout, delayed payment handling and full refunds (KO F7)
- Configurable email reminders before session expiry (KO F8)

Out:

- Zone and tariff administration (seed data only).
- MFA and email verification (not required for parking users).

## Flow

Follows the sequence diagrams (steps "Zona, vozilo, trajanje" to the success or failure redirect), with these additions:

1. The user opens checkout and the frontend generates an idempotency key ([ADR 0009](../decisions/0009-checkout-idempotency-key.md)). The user picks a zone, vehicle and hours, and sees the quoted price.
2. `Pay` sends the zone, vehicle, hours, the shown amount and the key. The server validates the rules, recomputes the price (409 if it changed), locks the vehicle row, rejects an overlapping active session, and saves the session (`PENDING_PAYMENT`) and the order (`CREATED`). It commits.
3. The server calls PSP init outside the DB transaction.
   - Success: the order becomes `PENDING_PAYMENT` and the server returns the `paymentUrl`.
   - PSP down or timeout: the server returns 503. Retrying with the same key reuses the order.
4. The webhook (or the authenticated status query) drives the order and session state ([ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md)). The success and failure pages only show the current state.

## Rules and validation

- Statuses, activation, expiry, abandoned payments, overlap: [ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md), refined for the webhook (mismatch, overlap definition, paid time) by [ADR 0028](../decisions/0028-parking-payment-confirmation.md)
- Pricing, durations, charging hours, price shown = price charged: [ADR 0011](../decisions/0011-parking-pricing.md)
- Time types and zone: [ADR 0012](../decisions/0012-time-handling.md)
- Double-click and retries: [ADR 0009](../decisions/0009-checkout-idempotency-key.md)
- Authentication: browser session ([ADR 0013](../decisions/0013-authentication-by-client-type.md), still `Proposed` team-wide, adopted here)
- Spec rule "dozvoljeni vremenski intervali" is read as the duration step, i.e. whole hours. Pending confirmation ([open questions](../open-questions.md)).

### Vehicles

- The license plate is normalized (Unicode NFC, whitespace and dashes removed, uppercased), then only its length is checked: 2–12 characters. Foreign, diplomatic and temporary plates must work, so neither the Serbian structure nor a character set is enforced: German district codes use umlauts (`TÜ`, `LÖ`), and some countries use non-Latin scripts (Chinese, Japanese, Arabic). 12 leaves room above the longest common formats (India uses 10).
- `UNIQUE (user_id, license_plate)` on the normalized value.
- Delete is a soft delete, allowed at any time, including during an active session. Sessions keep pointing at the row. It is a plain `deleted` column that every user-facing query filters explicitly, not Hibernate `@SoftDelete`: in Hibernate 7.4 a to-one association to a `@SoftDelete` entity can't be `LAZY` and doesn't resolve a deleted target, so a session would lose its vehicle (see the [F2 plan](../plans/parking-f2-vehicles.md) §1).
- Re-adding a deleted plate restores the soft-deleted row instead of inserting a new one. The restored vehicle keeps its ID and `created_at`, and its name is replaced with the new request's name. This avoids the unique constraint violation, keeps the vehicle's history linked, and stops delete + re-add from getting around the overlap rule.
- shortcut: overlap is checked per vehicle row (per user), not per plate across users. Two accounts holding the same plate could both park it. Upgrade if it matters.

### Data model changes against the diagram

| Entity | Change |
| --- | --- |
| `ParkingZone` | Remove `currency`. `minDurationMin`/`maxDurationMin` are multiples of 60. Add `chargingDays` (comma list of `DayOfWeek` names, e.g. `MONDAY,SATURDAY`). `extensionAllowed` and `maxExtensions` must agree (`maxExtensions = 0` exactly when extensions are not allowed). |
| `Tariff` | `pricePerHour` + `currency` form a `Money` embeddable. `daysOfWeek` is required (same encoding as `chargingDays`). |
| `ParkingOrder` | Add `user` and `idempotencyKey` (`UNIQUE (user_id, idempotency_key)`), `durationMin` (the order owns the bought time, so an extension order has its own), `version`, `updatedAt`. `merchantOrderId` is a random UUID separate from the ID. No `merchantTimestamp` column: the PSP gets `createdAt`, truncated to milliseconds so every retry sends the stored value. `paidAt` (the clamped PSP confirmation time, set exactly when a `SUCCESS` was applied, enforced by a `CHECK`) is set by the webhook (F5, [ADR 0028](../decisions/0028-parking-payment-confirmation.md)). `amount` + `currency` form a `Money` embeddable. `OrderStatus` adds `PENDING_PAYMENT`, `CANCELLED`, `REFUND_PENDING`, `REFUNDED`. |
| `ParkingSession` | Add `user` and `version`. No `durationMin` (on the order). `startTime`/`endTime` stay null until activation, enforced by a `CHECK`. |
| `StatusHistory` | `entityType` (`SESSION`/`ORDER`) + `entityId` instead of two FKs. `oldStatus` is null on the creation row. `actor` is the user whose request caused the change (checkout, and the PSP acknowledgement during it), `null` for system changes (webhook, jobs). `reason` says what triggered it. |
| `Vehicle` | `deleted` is a plain column filtered in the repository |
| `WebhookEvent` (new, F5) | Table `webhook_events`: `event_id` (primary key, the PSP's `eventId`), `order_id` (FK), `status`, `received_at`. One row per signed event for a known order, so redelivery is a no-op. |

In Java, references inside the parking DB are lazy `@ManyToOne` associations (`ParkingSession.user`/`vehicle`/`zone`, `ParkingOrder.user`/`session`, `StatusHistory.actor`). Reading only `getId()` on one doesn't load the row. `Vehicle.userId` and `AuditEvent.actorUserId` (F1, F2) are still plain IDs, and `StatusHistory.entityId` stays a plain ID because it points to a session or an order. Status changes are entity methods named for the event (`ParkingOrder.acknowledge`, `markPaid`, `fail`, `requireRefund`, `refundLatePayment`; `ParkingSession.activate`, `expire`, `cancel`): each checks the ADR 0010 transition, sets the fields that belong to the new state and returns the `StatusHistory` row, which the service saves in the same transaction. No public setter or generic `changeStatus` exists.

The diagram still needs re-exporting with these changes.

### Seed data

Four zones in `V4__zones_and_tariffs.sql` that together exercise the rules:

| Zone | Type | Hours | Charging | Extensions | Tariffs (RSD per hour) |
| --- | --- | --- | --- | --- | --- |
| Crvena zona | `ZONE` | 1 | Mon–Sat 07–21 | not allowed | Mon–Sat 07–21: 150.00 |
| Žuta zona | `ZONE` | 1–2 | Mon–Sat 07–21 | max 1 | Mon–Sat 07–21: 120.00 |
| Zelena zona | `ZONE` | 1–3 | Mon–Sat 07–21 | max 2 | Mon–Sat 07–18: 100.00, 18–21: 70.00 (tariff boundary) |
| Garaža Centar | `LOCATION` | 1–12 | every day 06–23 | max 3 | Mon–Fri 06–23: 90.00, Sat–Sun 06–23: 60.00 |

Tariff windows of one zone don't overlap, and all are daytime. The IDs are fixed (`a0000000-…-00000000000N` for zones, `b0000000-…` for tariffs).

## PSP contract

Parking implements [Parking → PSP](../api/parking-psp.md) for transaction initialization and full-refund requests, and [PSP → Parking](../api/psp-parking.md) for signed payment/refund webhooks and browser return redirects. The PSP delivers both event types from its retrying webhook outbox. Parking also queries merchant status as a fallback. Credentials and signing are in [ADR 0027](../decisions/0027-parking-psp-authentication.md).

What parking relies on:

- Initialization is idempotent on `merchantOrderId`, and the PSP never accepts a changed amount ([ADR 0003](../decisions/0003-idempotent-transaction-init.md)).
- The PSP reaches a final status for every transaction it created (payment deadline at most 30 minutes after init, plus the chosen method's own finite limit) and delivers it by webhook, retrying for at least 24 hours ([ADR 0005](../decisions/0005-status-notifications-outbox.md)).
- The webhook carries `occurredAt`, the PSP's success time, used to clamp `startTime` ([ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md)).
- The PSP appends `merchantOrderId` to the success, failed and error URLs, so the return pages know which order to load.

## Edge cases and special cases

| Case | Handling |
| --- | --- |
| 1. Amount change during payment | Price recomputed on checkout, 409 if it differs from the shown amount. The amount is fixed per order. Webhook amount and currency are checked against the order. |
| 2. A service is unavailable | PSP down at init: 503 and a retry with the same key. Parking down during a webhook: the PSP retries. Activation uses the PSP's success time. |
| 3. User abandons payment | `CREATED` orders cancelled after the TTL (15 min) by the TTL job, the session with them. `PENDING_PAYMENT` waits for the PSP's final status. |
| 4. Double payment | Idempotency key per checkout ([ADR 0009](../decisions/0009-checkout-idempotency-key.md)). Overlap check at activation, with refund. |
| 5. Delayed confirmation | Webhook retries and periodic merchant status checks |
| 6. Concurrent extension | Student 2: `@Version` on the session |
| 7. Expiry during extension payment | [ADR 0029](../decisions/0029-extension-paid-before-expiry.md): if `paidAt < oldEndTime`, reopen `EXPIRED → ACTIVE` after overlap checks; otherwise or on overlap, request a full refund. |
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

Secrets go in the root `.env` (gitignored, see `.env.example`), which Compose reads. Parking starts without them. `PSP_API_KEY` and `PSP_BASE_URL` exist since F4, `PSP_WEBHOOK_SECRET` since F5. Without the webhook secret every webhook gets 401, with an ERROR log `PSP_WEBHOOK_SECRET is not set`. The property is named `psp.webhook-signing-secret`, not `psp.webhook-secret`: Spring would bind the env var `PSP_WEBHOOK_SECRET` to the latter directly, and the env var would then beat the test profile's value.

| Var | Default | Notes |
| --- | --- | --- |
| `PSP_BASE_URL` | `http://payment-processor-backend:8083` | Server-to-server base URL |
| `PSP_API_KEY` | none | Secret, `psp_sk_…`. Issued by the PSP, sent as `Authorization: Bearer`. |
| `PSP_WEBHOOK_SECRET` | none | Secret, `psp_whsec_…`. Issued by the PSP, verifies webhook signatures. |
| `APP_JOBS_ORDER_TTL` (`app.jobs.order-ttl`) | `15m` | How long a `CREATED` order may wait before the job cancels it ([ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md) § Abandoned payments). Must be positive, otherwise startup fails. Not set in Compose. |

`app.jobs.enabled` (default `true`) exists only so the test profile can turn the scheduler off.

Configured in the PSP's client settings (not in parking): webhook URL `http://parking-backend:8082/api/payments/webhook`, and return URLs `http://localhost:5172/payment/success`, `/payment/failed` and `/payment/error`.

## Authentication (built, F1)

- `POST /api/auth/register` (201 `{id, email}`), `POST /api/auth/login` (200 `{id, email}`, session cookie), `POST /api/auth/logout` (204), `GET /api/auth/me` (200 or 401), `GET /api/auth/csrf` (204, sets the `XSRF-TOKEN` cookie).
- Everything else under the backend requires login (deny by default), except `/actuator/health` and `/error`. Unauthenticated requests get JSON 401, CSRF failures JSON 403.
- Session: `JSESSIONID` is `HttpOnly` + `SameSite=Lax`, with a 60 min idle timeout (since F5; parking users are outside PCI DSS req. 8, and a user paying at the PSP for up to 30 min should come back logged in), cookie-only tracking, a new session ID on login, and invalidation on logout. CSRF: cookie `XSRF-TOKEN`, header `X-XSRF-TOKEN`, required on every non-GET request, including login and register. The token is rotated on login.
- Email is trimmed and lowercased. Password: at least 8 characters, no composition rules, at most 72 bytes UTF-8 (the BCrypt limit; login enforces it too, so it never causes a 500). Stored as a BCrypt hash. Parking accounts are consumer accounts, outside PCI DSS req. 8 ([ADR 0014](../decisions/0014-pci-dss-scope-per-system.md)).
- Lockout (brute-force hardening, not a PCI control): 10 failed logins lock the account for 30 min. The password is always checked first, so a locked account responds like any other failure (same body, same timing). Failures during a lock don't extend it.
- Every failure returns the same 401 "Invalid email or password". **Accepted:** registering an existing email returns 409, which reveals that the account exists.
- `audit_event` rows: `REGISTER`, `LOGIN_SUCCESS`, `LOGIN_FAILURE` (attempted email, never the password), `ACCOUNT_LOCKED`, `LOGOUT`, with IP and time. shortcut: the IP is `getRemoteAddr()`, which in dev is the Vite proxy's container IP.
- Later features get the user with `@AuthenticationPrincipal AuthenticatedUser` (`id`, `email`).
- Data model additions not on the diagram: `audit_event`; `users.failed_login_attempts`, `users.locked_until`.

### How to try it locally

1. `docker compose --profile parking up --build --wait`
2. Open `http://localhost:5172`. You are sent to `/login`. Register, and you land on the home page logged in. Refreshing keeps you logged in. Log out sends you back to `/login`.
3. Audit rows: `docker compose exec parking-db psql -U postgres -d parking_system -c 'select action, actor_email, ip_address, created_at from audit_event order by created_at;'`

## Vehicles (built, F2)

- `GET /api/vehicles` (200, the caller's non-deleted vehicles as a JSON array sorted by plate), `POST /api/vehicles` (201 `{id, licensePlate, name, createdAt}`, 400 `errors.licensePlate` / `errors.name`, 409 if the caller already has the plate), `DELETE /api/vehicles/{id}` (204; 404 if unknown, already deleted or someone else's; 400 for a non-UUID ID).
- `name` is optional: trimmed, blank becomes `null`, at most 50 characters.
- Vehicle changes are not audited (not security events).

### How to try it locally

Log in at `http://localhost:5172` and open **Vehicles** in the header (`/vehicles`). Add, delete (with a confirmation dialog) and re-add plates there.

## Zones and pricing (built, F3)

- `GET /api/zones` (200, active zones sorted by name, each with its tariffs), `GET /api/zones/{id}` (200; 404 if unknown or inactive; 400 for a non-UUID ID), `POST /api/quotes` `{zoneId, durationMin}` → 200 `{zoneId, durationMin, price, tariffId, startsAt}` (computes only, saves nothing; `startsAt` is now). All require login; the quote needs CSRF like every POST.
- **Money JSON:** `{"amount": "300.00", "currency": "RSD"}`. The amount is a string at the currency's ISO 4217 scale, so the browser never treats it as a float. The `Money` record rejects an amount with more decimals than the currency allows and pads fewer (no rounding). The frontend shows exactly the decimals it receives.
- **Rule times** (`chargingFrom`, `timeFrom`, ...) are local Belgrade wall-clock times, sent as `"07:00:00"` and shown as-is. Days are arrays of `DayOfWeek` names.
- **Windows** are `[from, to)`: a start at exactly `chargingTo` (21:00) is free, a start at `chargingFrom` is charged. Tariff `validFrom`/`validTo` are inclusive dates. Windows can't cross midnight (`CHECK from < to`).
- **Checks and messages** (400): `"Duration must be between 1 and 3 hours in this zone"` (or `"... must be 1 hour ..."`), `"Duration must be a whole number of hours"`, `"Parking is free in this zone at this time"`. Unknown or inactive zone: 404 `"Zone not found"`. Zero or several matching tariffs: generic 500, with the zone and local time in the ERROR log.
- The zone's `[min, max]` range is checked by `ParkingZone.requireAllowedDuration`, not by `PricingService`. Pricing only checks whole hours, charging hours and the tariff, so extensions (F7) can use the same price function with their own duration rule.

### How to try it locally

Log in at `http://localhost:5172` and open **Zones** (`/zones`). For a quote with curl (register the account in the UI first):

```sh
B=localhost:5172/api; tok() { awk '$6=="XSRF-TOKEN"{print $7}' jar; }
curl -s -c jar -b jar $B/auth/csrf
curl -s -c jar -b jar -H "X-XSRF-TOKEN: $(tok)" -H 'Content-Type: application/json' \
  -d '{"email":"you@example.rs","password":"your-password"}' $B/auth/login
curl -s -c jar -b jar $B/auth/csrf   # login rotates the token
curl -s -c jar -b jar -H "X-XSRF-TOKEN: $(tok)" -H 'Content-Type: application/json' \
  -d '{"zoneId":"a0000000-0000-4000-8000-000000000003","durationMin":120}' $B/quotes
```

## Checkout (built, F4)

`POST /api/sessions` (login + CSRF):

```json
{"zoneId": "…", "vehicleId": "…", "durationMin": 120,
 "expectedPrice": {"amount": "200.00", "currency": "RSD"}, "idempotencyKey": "<UUID from the client>"}
```

→ **200** `{sessionId, merchantOrderId, orderStatus, paymentUrl}`, for a new and a repeated request alike. `paymentUrl` is set only while the order is `PENDING_PAYMENT` and the PSP returned one. Otherwise it is `null` and `orderStatus` says why (a closed order replayed, or a webhook got there first).

- **Order of checks**, in one transaction: zone active (404 `"Zone not found"`), the zone's duration range (400), the vehicle is the caller's and not deleted (404 `"Vehicle not found"`, row locked `FOR UPDATE`; Hibernate issues `FOR NO KEY UPDATE` on PostgreSQL), no active session for the vehicle (`ACTIVE` and `end_time > now`, 409 `"This vehicle already has an active parking session"`), price (400 whole hours / free), price equals `expectedPrice` in amount and currency. Then it saves the session (`PENDING_PAYMENT`), the order (`CREATED`) and two `status_history` rows, and commits.
- **Price changed:** 409 with the normal error body plus `price` (the current price). Nothing is saved, so the same key can be sent again with the new price. Other 409s have no `price`.
- **PSP call** outside any transaction ([Parking → PSP](../api/parking-psp.md)). Then a second transaction locks the order and moves it `CREATED → PENDING_PAYMENT` with the `pspTransactionId`.
  - Timeout, connection error, 5xx or 429: **503** `"Payment service unavailable, try again"`. The order stays `CREATED`. A retry with the same key reuses it, with the same `merchantOrderId`, amount and `merchantTimestamp`.
  - Any other PSP status, a response that doesn't match the order (`merchantOrderId`, amount, currency, unknown status, a `paymentUrl` that isn't absolute `http(s)`), or a missing `PSP_API_KEY`: generic **500**, ERROR log with the order ID. The order stays `CREATED`, and the TTL job cancels it (F6).
- **Same key again** (ADR 0009): the stored order is reused if zone, vehicle and duration match, else 409 `"This checkout was already started with different details"`. `expectedPrice` and the zone, vehicle and price rules aren't rechecked, so a retry after a tariff boundary still gets the stored price. A closed order (`PAID`, `FAILED`, `CANCELLED`, `REFUND_*`) returns its state without calling the PSP. Concurrent requests with one key: the vehicle lock and the unique `(user_id, idempotency_key)` give one order.
- **Frontend** `/checkout` (header "Park"): zone, vehicle and hours selects, live quote with its tariff window. A new key on every change, and on "Start over" after a closed order. The same key after a 409 price change and after a 503. Pay is disabled while a request runs and while there is no valid quote.

### How to try it locally

1. Without a PSP: `docker compose --profile parking up --build --wait`, log in, add a vehicle, open **Park** and pay. With no `PSP_API_KEY` you get a generic error (500). With a key in the root `.env` and the PSP not running, you get "Payment service unavailable" (503). In both cases the order stays `CREATED`.
2. With a PSP: the real merchant API is student 1's. Until it exists, checkout ends at the 503 above.
3. Orders and history:

   ```sh
   docker compose exec parking-db psql -U postgres -d parking_system \
     -c 'select status, merchant_order_id, psp_transaction_id, amount, currency, created_at from parking_orders order by created_at;' \
     -c 'select entity_type, old_status, new_status, reason, changed_at from status_history order by changed_at;'
   ```

## Payment confirmation (built, F5/F7)

`POST /api/payments/webhook` ([PSP → Parking](../api/psp-parking.md)): no login or CSRF, authenticated by the HMAC signature. No session is created.

- **Processing order:**
  1. Read the raw body (more than 16 KB → 400).
  2. Verify (each failure → 401, nothing changes): secret configured, the three headers present, `X-Timestamp` an integer within ±300 s, signature over `ts\nPOST\n<request URI>\n<body>` compared in constant time.
  3. Parse and validate the body (400): fields, sizes (64), a valid `PAYMENT` or `REFUND` event/status pair, a valid `Money`, `eventId = X-Event-Id`. A non-UUID `merchantOrderId` can't be ours → 404.
  4. One transaction: lock the order `FOR UPDATE` (404 if unknown). If `webhook_events` already has the `eventId`, answer 200 and change nothing (WARN; ERROR if it was used for another order). Otherwise store the event, then apply it (`session/service/PaymentLifecycleService.applyPayment`, which the status query also uses for payment results).
- **Outcomes** (always 200 once the event is stored):

  | Event | Order is `CREATED`/`PENDING_PAYMENT` | Order is `FAILED`/`CANCELLED` | Order is `PAID`/`REFUND_*` |
  | --- | --- | --- | --- |
  | `SUCCESS`, matches | `PAID`; lock the vehicle; overlap → `REFUND_PENDING` (`OVERLAP`), session `CANCELLED`; else session `ACTIVE`, and also `EXPIRED` if its paid time already ended | `REFUND_PENDING`, `paidAt` set, session stays `CANCELLED` | nothing (INFO) |
  | `SUCCESS`, mismatch | `PAID → REFUND_PENDING` (`AMOUNT_MISMATCH`/`TRANSACTION_MISMATCH`), session `CANCELLED`, ERROR alarm | `REFUND_PENDING`, reason names the mismatch, ERROR alarm | nothing, ERROR alarm |
  | `FAILED`/`ERROR`/`EXPIRED`, matches | `FAILED`, session `CANCELLED` | nothing (INFO) | nothing (INFO) |
  | `FAILED`/`ERROR`/`EXPIRED`, mismatch | nothing, ERROR alarm | nothing (INFO) | nothing (INFO) |

  "Mismatch" means the amount or currency differs, or a stored `pspTransactionId` differs. If the init response was lost, the webhook's `pspTransactionId` is stored instead.
- **Extension success (F7):** `paidAt` is compared with the old `endTime`. Per [ADR 0029](../decisions/0029-extension-paid-before-expiry.md), a payment made before expiry extends the session, even if the webhook arrives after the expiry job marked it `EXPIRED`; the vehicle overlap check runs before `EXPIRED → ACTIVE`. A payment made at/after the old end, or an overlap, records `REFUND_PENDING` and creates a refund intent. If the new `endTime` has already passed, history records both reactivation and re-expiry in the same transaction.
- **Refund result (F7):** a signed `REFUND/REFUNDED` event changes only an order in `REFUND_PENDING` to `REFUNDED`; duplicate events are idempotent and do not alter the session.
- **Times:** for an initial order, `paidAt = startTime = clamp(occurredAt, order.createdAt, receivedAt)` and `endTime = startTime + durationMin`. An extension preserves the existing `startTime` and extends the old `endTime` by its paid `durationMin`. History rows use `receivedAt`, actor `NULL`, and a reason naming the event. Rows written in one transaction can share `changed_at`; order them by the `old → new` chain.
- **Overlap** ([ADR 0028](../decisions/0028-parking-payment-confirmation.md)): another `ACTIVE` or `EXPIRED` session of the vehicle with `start < newEnd AND end > newStart`. Back-to-back sessions are fine. A vehicle deleted while its payment was pending still gets its session.
- **Lock order:** order → vehicle. Checkout locks only the vehicle (then inserts), and its second transaction only the order, so the two can't deadlock.
- `GET /api/orders/{merchantOrderId}` (login): `{merchantOrderId, type, status, amount, durationMin, createdAt, paidAt, session: {id, status, startTime, endTime, zoneName, licensePlate}}`. 404 for an unknown or someone else's order, 400 for a non-UUID. No PSP or bank IDs.
- **Return pages** `/payment/success`, `/payment/failed`, `/payment/error`: one page that ignores which URL it is on. It loads the order by `merchantOrderId` and polls every 2 s while it is `CREATED`/`PENDING_PAYMENT`, for at most 60 s, then shows "Still processing". Texts: "Parking active until …" (Belgrade time), "Paid, but the paid time already ended", "Payment failed", "Payment not completed", "Payment received but couldn't be used; it will be refunded", "Payment not found".
- **Logged out on return:** `RequireAuth` remembers the page, and login sends the user back to it (in-app paths only).

### How to try it locally

1. Generate a secret into the root `.env`: `printf 'PSP_WEBHOOK_SECRET=psp_whsec_%s\n' "$(head -c32 /dev/urandom | basenc --base64url | tr -d '=')" >> .env`, then `docker compose --profile parking up --build --wait`.
2. Get an order: check out in the UI. Without a PSP it stays `CREATED` (503), which is enough. Take its `merchant_order_id` from `parking_orders`.
3. Write the body to `body.json` (use the order's amount, and `pspTransactionId` as stored, or any value for a `CREATED` order) and send it with the shell snippet from the [contract](../api/psp-parking.md#example). The order becomes `PAID` and the session `ACTIVE`. The same body again → 200, no new history rows. A changed body → 401.
4. With a local PSP stub that renders Success/Fail/Expire buttons and signs the webhook (not committed), the browser flow is Park → Pay → stub → button → `/payment/...?merchantOrderId=...`.
5. Inspect:

   ```sh
   docker compose exec parking-db psql -U postgres -d parking_system \
     -c 'select merchant_order_id, status, paid_at from parking_orders order by created_at;' \
     -c 'select event_id, status, received_at from webhook_events order by received_at;' \
     -c 'select entity_type, old_status, new_status, reason, changed_at from status_history order by changed_at;'
   ```

## Sessions, history and jobs (built, F6)

- **Endpoints** (login, every query scoped by the caller's `userId`; another user's ID is 404 like an unknown one, a non-UUID 400):

  | Endpoint | Returns |
  | --- | --- |
  | `GET /api/sessions/active` | `[{id, status, zoneName, licensePlate, startTime, endTime}]`: `ACTIVE` and `endTime > now`, `endTime` ascending, not paged |
  | `GET /api/sessions/history?page=&size=` | `{items, page, size, totalElements, totalPages}` of the same items: `ACTIVE`/`EXPIRED` with `endTime <= now`, newest first (`startTime desc, id desc`) |
  | `GET /api/sessions/{id}` | `{id, status, zoneName, zoneAddress, licensePlate, startTime, endTime, createdAt, orders}`, orders oldest first |
  | `GET /api/orders?page=&size=` | Page of `{merchantOrderId, type, status, amount, durationMin, createdAt, paidAt, pspTransactionId, sessionId, zoneName, licensePlate}`: every order of the caller, any status or type, `createdAt desc, id desc` |

- **History hides** `CANCELLED` and `PENDING_PAYMENT` sessions: they never held paid time, and abandoned checkouts would crowd out the rest. Their orders are still in the payments list, and their detail is reachable by ID.
- **Display status:** session responses report `ParkingSession.displayStatus(now)`, which shows an `ACTIVE` session past its `endTime` as `EXPIRED` before the job has run (ADR 0010: time decides). `GET /api/orders/{merchantOrderId}` (F5) still reports the stored status, at most a minute stale.
- **Paging:** Spring Data `Pageable`, default size 20, max 50 (`spring.data.web.pageable.*`). A larger size is clamped to 50, a negative page to 0. The client's `sort` is ignored: the service sets a fixed sort, so no client-chosen property reaches the query.
- `status_history` is not exposed to users (its reasons carry event IDs and PSP details), so ADR 0028's note about ordering same-timestamp rows doesn't apply to any view.
- **Jobs** (`session/job/SessionJobs`, `@Scheduled(fixedDelay = 1 min)`, first run at startup; logic in `session/service/SessionJobService`). Each reads candidate IDs, then handles each row in its own transaction: re-check, then the entity method, which returns the history row. A failing row is logged at ERROR and the run goes on. A run that changed rows logs the count and elapsed ms.

  | Job | Candidates | Per row | History |
  | --- | --- | --- | --- |
  | Abandoned orders | `CREATED` and `createdAt <= now - app.jobs.order-ttl` | Lock the order (`FOR UPDATE`, serializes with the webhook and checkout's acknowledge), `CREATED → CANCELLED`. An `INITIAL` order's session `PENDING_PAYMENT → CANCELLED`; an `EXTENSION` order leaves its session alone. `PENDING_PAYMENT` orders are never touched. | `ORDER_TTL`, `ORDER_CANCELLED`, `changed_at = now` |
  | Expiry | `ACTIVE` and `endTime <= now` | No lock: the session's `@Version` fails the commit if anything changed it meanwhile; the row is skipped (INFO) and retried next run | `SESSION_ENDED`, `changed_at = endTime` |

  Actor `NULL`. A row changes exactly once even with two instances. A success webhook racing the TTL job ends either `PAID`/`ACTIVE` or `CANCELLED → REFUND_PENDING` with the session `CANCELLED`, never `PAID` with a cancelled session.
- **Load** (decision 14 of the plan, measured on PostgreSQL with the stack up, 2026-12-06): 2,000 `ACTIVE` sessions ended at once → one expiry run, 902 ms. 2,000 abandoned `CREATED` orders → one TTL run, 1,861 ms. Every row changed exactly once. The expiry candidate query uses `ix_parking_sessions_vehicle_status`; the order query is a sequential scan, cheap at this size. No job indexes added. Add `(status, end_time)` / `(status, created_at)` if a run takes more than a few seconds.
- **Frontend:** home page = active sessions as cards with a live `h:mm:ss` countdown (`components/Countdown.jsx`); at 0 it shows "Ended" and refetches. `/history`: Parking and Payments tables, each with its own pager. `/sessions/:id`: session fields, countdown, extension quote/checkout when eligible, and its payment history. Times are Belgrade time.

### How to try it locally

1. Full flow (with the local PSP stub from F5, not committed): register → Vehicles → Park → Pay → stub "Success" → Home shows the session with a ticking countdown.
2. Expiry: `docker compose exec parking-db psql -U postgres -d parking_system -c "update parking_sessions set end_time = now() + interval '1 minute' where id = '<session id>';"`, reload Home and watch it reach "Ended". Within a minute the session is `EXPIRED` and listed in History with amount, currency and transaction ID.
3. TTL: `docker compose stop payment-processor-backend`, check out (503, order `CREATED`), then `update parking_orders set created_at = created_at - interval '16 minutes' where merchant_order_id = '<id>';`. Within a minute order and session are `CANCELLED`; History → Payments shows "Not completed", Parking doesn't list it.
4. History rows: `select entity_type, old_status, new_status, reason, changed_at from status_history where reason in ('ORDER_TTL', 'ORDER_CANCELLED', 'SESSION_ENDED') order by changed_at;`

## Extensions and expiry reminders (built, F7/F8)

### Extension checkout and refund

- `POST /api/sessions/{id}/extension-quotes` (login + CSRF) accepts `{durationMin}` and returns the server-calculated `{zoneId, durationMin, price, tariffId, startsAt}`. `startsAt` is the current session `endTime`, not the current clock time, so pricing follows the tariff active when the added parking begins. It is owner-scoped and checks active time, zone rules, pending orders and extension limit.
- `POST /api/sessions/{id}/extensions` (login + CSRF) accepts `{durationMin, expectedPrice, idempotencyKey}` and returns `{sessionId, merchantOrderId, orderStatus, paymentUrl}`. The backend recomputes the price and validates ownership, zone permission, duration, remaining extension count, unresolved orders and current session status. Repeating the same key and details reuses the order. The PSP init call is outside the database transaction; the session does not change until a verified `SUCCESS` webhook.
- A paid extension adds its duration to the current `endTime`, preserving the session's original start and paid amount history. `SessionDetailPage.jsx` shows duration choices, server quote and order status, then sends the browser to the PSP payment page when a URL is returned. The server response remains authoritative; a changed price returns 409 and the UI presents the revised amount before retrying with the same key.
- Late success follows [ADR 0029](../decisions/0029-extension-paid-before-expiry.md). If `paidAt < oldEndTime`, Parking checks overlap under the vehicle lock and can apply `EXPIRED → ACTIVE`; if the new end is already past, it records re-expiry in the same transaction. Payment at/after the old end or an overlap leaves the order `REFUND_PENDING` and writes a refund intent to the outbox.
- The Parking refund worker calls the idempotent full-refund endpoint outside its transaction ([Parking → PSP](../api/parking-psp.md#post-apimerchanttransactionstransactionidrefund)). The PSP stores an idempotent refund intent and calls the existing Bank reversal API. Only a signed `REFUND/REFUNDED` webhook moves the Parking order to `REFUNDED`; a definitive reversal rejection leaves it pending for manual review. The event contracts are in [PSP → Parking](../api/psp-parking.md#statuses-delivered).

```mermaid
sequenceDiagram
    actor Driver
    participant Parking
    participant PSP
    participant Expiry as Expiry job
    participant Bank
    Driver->>Parking: POST extension-quotes
    Parking-->>Driver: Server-calculated price and startsAt
    Driver->>Parking: POST extensions with expectedPrice and idempotencyKey
    Parking->>Parking: Validate owner, zone, limits and price; persist EXTENSION order
    Parking->>PSP: Initialize transaction (outside DB transaction)
    PSP-->>Driver: paymentUrl
    Driver->>PSP: Complete payment
    opt Expiry job runs before the payment webhook
        Expiry->>Parking: ACTIVE → EXPIRED; record history
    end
    PSP->>Parking: Signed PAYMENT/SUCCESS with paidAt
    Parking->>Parking: Deduplicate event; lock order and vehicle; check overlap
    alt paidAt < oldEndTime and no overlap
        Parking->>Parking: Extend endTime; EXPIRED → ACTIVE if needed; enqueue current reminder
        opt New endTime is already past
            Parking->>Parking: ACTIVE → EXPIRED; record both history rows
        end
    else paidAt >= oldEndTime or overlap
        Parking->>Parking: Set REFUND_PENDING; persist refund outbox intent
        Parking->>PSP: POST full refund (worker, outside DB transaction)
        PSP->>Bank: Existing idempotent reversal API
        Bank-->>PSP: Reversal outcome
        alt Reversal confirmed
            PSP->>Parking: Signed REFUND/REFUNDED webhook
            Parking->>Parking: Set REFUNDED; record order history
        else Definitive reversal rejection
            PSP-->>Parking: No refund success event; retain REFUND_PENDING for review
        end
    end
```

### Email reminder outbox

- When a session becomes active or its paid extension changes `endTime`, Parking stores a reminder intent with that exact end-time snapshot. The unique `(session_id, end_time_snapshot)` constraint prevents duplicate intents for the same session end.
- Default delivery is 5 minutes before `endTime` (`app.notifications.reminder-interval`, environment variable `PARKING_REMINDER_INTERVAL`, ISO-8601 duration such as `PT5M`). The scheduled sender rechecks the snapshot against the current session immediately before sending; a superseded reminder becomes `STALE` and is not emailed.
- SMTP sends run outside the session transaction. Failures are retried from the outbox; only the zone, plate, expiry time and session link are included in the message. Parking uses its own `PARKING_SMTP_*` and `PARKING_EMAIL_FROM` settings; the defaults match the PSP transport (Gmail host/port, authentication, required STARTTLS and 5-second timeouts). The public URL remains configured through `PARKING_PUBLIC_URL`.
- `SessionReminderJobsTests` covers the default five-minute due time, one effective reminder for a current end-time, stale reminders after extension and retry after an SMTP exception. The `ExtensionControllerTests`, `ExtensionPaymentWebhookTests` and `SessionReminderJobsTests` cover the extension and notification behavior.

### How to try it locally

1. With Parking and PSP running and a seeded zone that allows extensions, open an active session's detail page, select an allowed duration, confirm the quoted price, then choose **Produži i plati**. The browser redirects to the PSP; the session end-time changes only after the signed success webhook.
2. To exercise a late webhook, set the test clock/session times so `paidAt` is before the old end while delivery occurs after it, then check `status_history` for `EXPIRED → ACTIVE`. If overlap or late payment applies, inspect the Parking refund request and wait for the signed refund result.
3. Configure the independent `PARKING_SMTP_USERNAME` and `PARKING_SMTP_PASSWORD`, and optionally `PARKING_EMAIL_FROM`. To match PSP transport behavior, use `PARKING_SMTP_HOST=smtp.gmail.com`, `PARKING_SMTP_PORT=587`, `PARKING_SMTP_AUTH=true` and `PARKING_SMTP_STARTTLS=true`. Set `PARKING_PUBLIC_URL`, then inspect `session_reminders` for `PENDING`, `SENT` and `STALE` rows.

## Tests

Built (F6): `session/model/ParkingOrderTests#cancelAbandoned*` (row fields, never from `PENDING_PAYMENT`, `PAID`, `FAILED`), `session/model/ParkingSessionTests#displayStatus*` (before, at and after `endTime`; other statuses), `session/repository/ParkingSessionRepositoryTests#history*` (`endTime == now` is history, not active; never-started and other users' sessions excluded; order and count), `session/service/SessionJobServiceTests` (AC6.4 15-minute boundary with both history rows, younger order kept, `PENDING_PAYMENT` untouched by both jobs, extension order leaves its session, AC6.5 `changed_at = endTime`, `endTime` exactly now, second run changes nothing, two concurrent runs of each job change every row once), `session/service/JobWebhookRaceTests` (AC6.6 both orders and 20 concurrent races), `config/SchedulingConfigTests` (both jobs registered with a 1 min delay, job service mocked), `session/controller/SessionControllerTests` (AC6.1–6.3: own live sessions only, history paging and order, hidden statuses, display status, page-size bounds, ignored client sort, deleted vehicle still shown, detail with orders oldest first, 404 for another user and unknown IDs, 401), `session/controller/OrderControllerTests#list*` (own orders newest first and paged with failed and cancelled ones, page-size bounds, ignored client sort, 401).

Built (F7/F8): `session/controller/ExtensionControllerTests` (owner scoping, extension quote at the tariff boundary, validation, price mismatch, idempotency and limits), `session/service/ExtensionPaymentWebhookTests` and `session/service/JobWebhookRaceTests` (late payment after expiry, overlap/refund and expiry-job race), `notification/job/SessionReminderJobsTests` (five-minute default, current end-time, stale intent and SMTP retry).


Built (F5): `session/model/ParkingOrderTests` (`markPaid`, `fail`, `requireRefund`, `refundLatePayment`: fields and rows, a stored `pspTransactionId` is never overwritten, illegal transitions change nothing), `session/model/ParkingSessionTests` (`activate` sets times and status together, `expire`, `cancel`, illegal transitions), `session/repository/ParkingSessionRepositoryTests` (overlap boundaries, `EXPIRED` counts, sessions without times and other vehicles don't), `session/service/PaymentLifecycleClampTests`, `payment/service/WebhookSignatureVerifierTests` (OpenSSL known-answer vector, each header, timestamp format and ±300 s boundaries, flipped byte, other path, uppercase/short/long signatures, empty secret, nothing secret in logs), `payment/controller/WebhookControllerTests` (AC5.1–5.15: activation, clamp, late delivery, already-ended paid time, retries, every mismatch, failures from `CREATED` and `PENDING_PAYMENT`, duplicates, late success after failure or cancel, ignored failures, overlap rules, deleted vehicle, 404, 401 cases, 400 cases, oversized body, no body in logs), `payment/controller/WebhookMissingSecretTests`, `payment/controller/PaymentConcurrencyTests` (8 threads: one event, eight events for one order, eight orders for one vehicle → one activation), `session/controller/OrderControllerTests`, `auth/AuthSessionCookieTests#webhookStartsNoSession` (real Tomcat). `support/TestWebhooks` builds and signs bodies with its own `Mac`.

Built (F4), in subpackages that mirror `session/{model,repository,service,controller}` and `payment/client`: `session/model/OrderStatusTests` and `SessionStatusTests` (every allowed and rejected transition against the ADR 0010 table), `session/model/ParkingOrderTests` (creation rows, `acknowledge` sets the transaction ID and status together and returns the row, an illegal transition changes nothing), `payment/client/PspClientTests` (`@RestClientTest` + `MockRestServiceServer`: exact four-field body, bearer header, unknown response fields ignored, timeout/connection error/5xx/429 → 503, other statuses and redirects → 500, broken responses, missing key without an HTTP call, the key never in logs or messages), `session/controller/CheckoutControllerTests` (`@MockitoBean PspClient`; AC4.1–4.15: rule violations save nothing and don't call the PSP, 409 price body, active/expired/pending sessions, same-key reuse, key reused with other details, other user's key, closed-order replay, tariff boundary retry, 503 keeps the order, no transaction during the PSP call, status history, a different `pspTransactionId` on retry), `session/service/CheckoutConcurrencyTests` (8 threads with one key → one order and one acknowledgement; 8 keys for one vehicle → 8 orders), `WebSetupTests` (503 and 409-with-price bodies, H2 `LOCK_TIMEOUT`), `ParkingsystemApplicationTests` (starts without `PSP_API_KEY`). `support/TestSessions` puts sessions and orders into states F4 can't reach yet, through JDBC; `support/TestVehicles` creates a vehicle, `support/TestPsp` builds the mocked PSP answer.

Built (F3): `common/MoneyTests` (scale check and padding, unknown currencies, nulls, exact multiplication), `zone/PricingServiceTests` (whole hours, charging hours boundaries, missing and overlapping tariffs, inclusive validity dates, tariff at start across 18:00, DST with hardcoded UTC instants), `zone/ParkingZoneTests` (duration range and messages), `zone/DaysOfWeekConverterTests`, `zone/ZoneSeedTests` (every charging hour of every seeded zone has exactly one tariff), `zone/ZoneControllerTests` (response shape incl. string amounts, inactive and unknown zones, 401), `zone/QuoteControllerTests` (price from the injected clock, tariff boundary, nothing saved, rule violations, validation, 404, generic 500 for a misconfigured zone, 401, CSRF).

Built (F2): `vehicle/LicensePlatesTests` (normalization, NFC, Turkish locale, length boundaries, any character set, empty input), `vehicle/VehicleControllerTests` (create, validation, 409 after normalization, two users with the same plate, list scoping and order, soft delete, another user's ID → 404, restore of the same row, 401, CSRF), `vehicle/VehicleRepositoryTests` (a deleted vehicle still loads by ID). `support/TestUsers` logs a test user in without BCrypt.

Built (F1): `auth/AuthControllerTests` (register, normalization, duplicate 409, password policy boundaries, login, CSRF, session ID change, identical failures, lockout and unlock with a mutable `Clock`, `me`, logout, audit rows), `auth/AuthSessionCookieTests` (real Tomcat: cookie attributes, 60 min timeout, the old cookie is rejected after logout, the webhook starts no session), `WebSetupTests` (deny by default, CSRF, health, error mapping).
