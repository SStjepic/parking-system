# PSP → Parking: signed payment/refund webhooks and return redirect

- **Provider:** Parking (any PSP client provides the same endpoint and pages)
- **Consumer(s):** PSP
- **Status:** Parking receives payment and refund events; PSP's merchant webhook outbox delivers both asynchronously.
- **Owners:** Parking: student 3; PSP: student 1 (confirm)
- **Decisions:** [ADR 0027](../decisions/0027-parking-psp-authentication.md) (signing), [ADR 0005](../decisions/0005-status-notifications-outbox.md) (outbox), [ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md) (how parking applies statuses)

## Flow

1. Parking initializes a transaction and sends the buyer to the PSP ([Parking → PSP](parking-psp.md)).
2. When the transaction reaches a final payment status, the PSP notifies parking by a signed webhook. Parking also reads the authenticated merchant status API to recover missing payment notifications.
3. If parking requests a full refund, the PSP reverses the bank payment and sends a separate signed `REFUND/REFUNDED` webhook event after confirmation ([Parking → PSP](parking-psp.md#post-apimerchanttransactionstransactionidrefund)).
4. Once the buyer's payment ends, the PSP sends the browser back to parking's return page for the outcome. This is for display only.

Conventions (JSON, times, money, errors, changes) and the transaction statuses are defined in [Parking → PSP](parking-psp.md#common-conventions). This contract covers both final payment outcomes and the asynchronous result of the full-refund request.

## Responsibilities

PSP:

1. Issue the client's webhook secret, show it once, and let the client regenerate it. Store it only encrypted at rest ([ADR 0027](../decisions/0027-parking-psp-authentication.md)).
2. Store the client's `webhookUrl`, `successUrl`, `failedUrl` and `errorUrl` in its client configuration. Never take them from a request.
3. Notify the client of every final payment status and confirmed refund by a signed webhook, delivered at least once from an outbox, with retries, isolated per client.
4. Send the buyer's browser to the return URL for the outcome, with `merchantOrderId` appended.

Parking:

1. Keep the webhook secret in an environment variable only (`PSP_WEBHOOK_SECRET`), and never log it.
2. Verify the timestamp and signature before parsing the body.
3. Deduplicate on `eventId`.
4. Check `amount` and `currency` against the stored order. Check `pspTransactionId` too once parking has stored it (it hasn't if the init response was lost).
5. Apply payment and refund outcomes per [ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md) and [ADR 0029](../decisions/0029-extension-paid-before-expiry.md), and give the same end state whatever order events arrive in.
6. Serve the return pages. They show the order's state as stored by parking, loaded through an endpoint scoped to the logged-in user. The query parameter and the URL the buyer landed on are never trusted as a status.
7. Activate a session only on a verified `SUCCESS` from a webhook or authenticated merchant status query.

## Configuration exchanged once per client

| Value | Issued by | Kept by the other side as |
| --- | --- | --- |
| Webhook secret | PSP | Parking: env `PSP_WEBHOOK_SECRET` |
| `webhookUrl` | Parking | PSP client configuration. Dev: `http://parking-backend:8082/api/payments/webhook` (server to server) |
| `successUrl`, `failedUrl`, `errorUrl` | Parking | PSP client configuration. Dev: `http://localhost:5172/payment/success`, `/payment/failed`, `/payment/error` (browser) |

Production uses HTTPS for all of them (PCI DSS req. 4, [ADR 0014](../decisions/0014-pci-dss-scope-per-system.md)).

## Authentication

```http
X-Event-Id: <eventId>
X-Timestamp: <Unix epoch seconds of this delivery attempt>
X-Signature: <lowercase hex HMAC-SHA256, 64 characters>
```

- **Secret:** `psp_whsec_` + 32 random bytes from `SecureRandom`, base64url without padding. The HMAC key is the UTF-8 bytes of the full secret string, prefix included.
- **Signed string** (UTF-8), the same canonical form as [ADR 0015](../decisions/0015-timestamped-hmac-for-psp-bank.md):

  ```
  <X-Timestamp> + "\n" + "POST" + "\n" + <raw path and query of the request> + "\n" + <exact body bytes>
  ```

  The path and query are those of the configured `webhookUrl` as sent on the request line, e.g. `/api/payments/webhook`. There is no `?` when the URL has no query.
- **Timestamp:** `X-Timestamp` is the time the attempt is sent, and every retry is signed again. It is never `occurredAt`, so a retry stays inside the tolerance however late it is.
- **Checks:** before reading the JSON, parking checks, in this order:
  1. All three headers are present.
  2. `X-Timestamp` is an integer within ±300 seconds of parking's clock.
  3. The signature matches, compared in constant time (`MessageDigest.isEqual`).

  Any failure gets 401 and changes nothing. Then parking parses the body and requires `eventId` to equal `X-Event-Id` (otherwise 400).
- **Replays** inside the 300-second window are harmless, because processing is idempotent on `eventId` and on the order's state.

## Endpoints

### `POST /api/payments/webhook`

Receives the final payment status of a transaction. The PSP sends it to the client's configured `webhookUrl`. Idempotent: yes, on `eventId`. Different events about one order are made safe by the order's state machine.

Request headers: `Content-Type: application/json`, plus `X-Event-Id`, `X-Timestamp` and `X-Signature` ([Authentication](#authentication)).

Request body:

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `eventId` | string | yes | Unique per event, at most 64 characters (UUID in practice). The same in every retry of this event. Equal to `X-Event-Id`. |
| `type` | string | yes | `PAYMENT` for a payment result; `REFUND` for a confirmed full refund |
| `merchantOrderId` | string | yes | The merchant's order, at most 64 characters |
| `pspTransactionId` | string | yes | As returned by initialization, at most 64 characters |
| `status` | string | yes | For `PAYMENT`: `SUCCESS`, `FAILED`, `ERROR` or `EXPIRED` ([Statuses](parking-psp.md#statuses)). For `REFUND`: `REFUNDED` only. |
| `amount` | decimal string | yes | The transaction's amount as initialized. Never a converted amount: a QR payment in RSD for a EUR transaction still reports EUR. |
| `currency` | string | yes | The transaction's currency as initialized |
| `occurredAt` | ISO-8601 instant | yes | When the PSP reached this status. For `SUCCESS`, when the payment method confirmed the funds (bank reservation, PayPal capture, chain confirmation). |
| `paymentMethod` | string or null | yes | `CARD`, `QR`, `PAYPAL` or `CRYPTO`. `null` if the buyer never chose one. |
| `globalTransactionId` | string or null | yes | The bank's `GLOBAL_TRANSACTION_ID`, at most 64 characters. Set for `SUCCESS` with `CARD` or `QR` and for `REFUND`; otherwise `null`. The PSP keeps other method references itself, linked to `pspTransactionId`. Parking validates the length and doesn't store it. |

Response: any `2xx` means "delivered, stop". The body is ignored.

| Status | When | PSP behavior |
| --- | --- | --- |
| 200 | Processed. Also used for a duplicate `eventId`, a status that parking's state machine ignores, and a mismatch (amount, currency or `pspTransactionId`) that parking recorded and raised an alarm for. Retrying would change nothing. | Stop |
| 400 | A body larger than 16 KB (checked before the signature), or a valid signature with a malformed body, an unknown `type` or invalid `type`/`status` pair, or `eventId` ≠ `X-Event-Id` | Retry, then alert |
| 401 | Missing headers, stale timestamp or invalid signature | Retry, then alert |
| 404 | Unknown `merchantOrderId`. This can't happen in normal operation, because parking commits the order before initialization. | Retry, then alert |
| 5xx, timeout | Parking failed | Retry |

Parking answers within 5 seconds. Processing is one short DB transaction with no outbound calls.

## Statuses delivered

- **What is sent:** one `PAYMENT` event for each final status the transaction reaches (`SUCCESS`, `FAILED`, `ERROR`, `EXPIRED`). `CREATED` and `PENDING` are never sent.
- **After `SUCCESS`:** no further `PAYMENT` event is sent for that transaction.
- **Refund result:** a confirmed bank reversal creates one distinct `REFUND` event with status `REFUNDED`. It is stored in the PSP webhook outbox and retried with the same `eventId` and body until Parking acknowledges it. Repeated refund requests and bank callbacks cannot create duplicate refund outcomes.
- **Definitive reversal rejection:** it does not produce a refund webhook because the funds have not been returned. The merchant refund API reports `409` on a subsequent retry so Parking can alert for manual review while retaining `REFUND_PENDING`.
- **Parking's refund mapping:** `REFUNDED` changes an order from `REFUND_PENDING` to `REFUNDED` and records history. It does not activate or cancel a parking session.
- **Money after a failure:** funds may be confirmed after the PSP already reported `FAILED`, `ERROR` or `EXPIRED`, e.g. through a late bank callback. The PSP then records the money and sends a `SUCCESS` event with a new `eventId`. It never hides received money, and parking refunds the payment ([ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md): `REFUND_PENDING`).
- **Parking's mapping** (per ADR 0010): `SUCCESS` → order `PAID`, which activates the session, or goes to `REFUND_PENDING` if activation is impossible. `FAILED`, `ERROR` and `EXPIRED` → order `FAILED`.
- **Mismatches** ([ADR 0028](../decisions/0028-parking-payment-confirmation.md)): "recorded" means parking stores the event, and a mismatched `SUCCESS` for an open order sends the order to `REFUND_PENDING`, since money may have moved. A mismatched failure event changes nothing. Both raise an alarm (ERROR log).

## Browser redirect

The PSP sends the browser to the client's configured URL for the outcome:

| Final status | URL |
| --- | --- |
| `SUCCESS` | `successUrl` |
| `FAILED` | `failedUrl` |
| `ERROR`, `EXPIRED` | `errorUrl` |

- **The parameter:** the PSP appends `merchantOrderId`, URL-encoded, after `?` or `&` depending on whether the configured URL already has a query. Example: `http://localhost:5172/payment/success?merchantOrderId=3f2c...`.
- **How:** a `303 See Other` or an automatic navigation from the PSP page are both fine.
- **The redirect is informational.** It may arrive before the webhook, or never (closed tab, lost connection, spec special case 3). Parking's page loads the order from parking, waits while it is still pending, and changes nothing itself.

## Timeouts, retries, failure handling

- **Delivery** is at least once. The PSP writes the event to its outbox in the same DB transaction as the status change, and a sender delivers it ([ADR 0005](../decisions/0005-status-notifications-outbox.md)).
- **Timeouts:** the PSP waits at most 5 seconds for a response and doesn't follow redirects (a 3xx counts as a failure).
- **Retries:** any non-2xx response, timeout or connection error is retried with exponential backoff. The first retry is after 10 seconds, the interval doubles up to at most 1 hour, and retries continue for at least 24 hours.
- **Giving up:** after that, the PSP marks the delivery failed and raises an alert (ERROR log, audit). The transaction's status at the PSP doesn't change.
- **Retry content:** every retry carries the same `eventId` and body content, with a new `X-Timestamp` and signature.
- **Order:** events can arrive late, more than once, and in any order.
- **Isolation:** a slow or failing client delays only its own deliveries (spec performance scenarios 2 and 3).

## Security notes

- Neither side logs the webhook secret, the `X-Signature` header or full webhook bodies. Log `merchantOrderId`, `pspTransactionId`, `eventId` and statuses instead.
- The return and webhook URLs come only from the PSP's client configuration (no open redirects).
- Parking's return pages look the order up only for the logged-in user, so a changed `merchantOrderId` in the URL returns 404.
- HMAC authenticates the webhook but doesn't encrypt it. TLS is required outside local development.

## Example

```http
POST /api/payments/webhook HTTP/1.1
Host: parking-backend:8082
Content-Type: application/json
X-Event-Id: 5d6e7f80-1a2b-4c3d-8e9f-0a1b2c3d4e5f
X-Timestamp: 1796472200
X-Signature: <hex HMAC-SHA256 of "1796472200\nPOST\n/api/payments/webhook\n" + body>

{"eventId":"5d6e7f80-1a2b-4c3d-8e9f-0a1b2c3d4e5f","type":"PAYMENT","merchantOrderId":"3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f","pspTransactionId":"9b1e4f2a-7c3d-4e5f-8a6b-1c2d3e4f5a6b","status":"SUCCESS","amount":"300.00","currency":"RSD","occurredAt":"2026-12-05T12:03:10Z","paymentMethod":"CARD","globalTransactionId":"GTX-20261205-000123"}
```

A confirmed bank reversal uses the same signed headers and endpoint with a distinct event ID:

```json
{"eventId":"8a7b6c5d-4e3f-4a2b-9c8d-7e6f5a4b3c2d","type":"REFUND","merchantOrderId":"3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f","pspTransactionId":"9b1e4f2a-7c3d-4e5f-8a6b-1c2d3e4f5a6b","status":"REFUNDED","amount":"300.00","currency":"RSD","occurredAt":"2026-12-05T12:05:10Z","paymentMethod":"CARD","globalTransactionId":"GTX-20261205-000123"}
```

Signing in a shell, for manual tests. `body.json` holds the exact body bytes, and `EVENT_ID` must equal its `eventId`:

```sh
EVENT_ID=5d6e7f80-1a2b-4c3d-8e9f-0a1b2c3d4e5f
TS=$(date +%s)
SIG=$( { printf '%s\nPOST\n/api/payments/webhook\n' "$TS"; cat body.json; } \
  | openssl dgst -sha256 -hmac "$PSP_WEBHOOK_SECRET" -hex | awk '{print $NF}')
curl -s -X POST localhost:8082/api/payments/webhook -H 'Content-Type: application/json' \
  -H "X-Event-Id: $EVENT_ID" -H "X-Timestamp: $TS" -H "X-Signature: $SIG" \
  --data-binary @body.json
```

Redirect after the payment:

```http
HTTP/1.1 303 See Other
Location: http://localhost:5172/payment/success?merchantOrderId=3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f
```
