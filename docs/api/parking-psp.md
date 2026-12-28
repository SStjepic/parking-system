# Parking → PSP: transaction initialization and full refund

- **Provider:** PSP
- **Consumer(s):** Parking (any PSP client integrates the same way)
- **Status:** Transaction initialization and the asynchronous full-refund request are implemented for the PSP's current bank-backed methods. Merchant status queries are also implemented.
- **Owners:** PSP: student 1 (confirm); Parking: student 3; extension consumer: student 2
- **Decisions:** [ADR 0027](../decisions/0027-parking-psp-authentication.md) (credentials), [ADR 0003](../decisions/0003-idempotent-transaction-init.md) (idempotent init), [ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md) (how parking applies statuses), [ADR 0029](../decisions/0029-extension-paid-before-expiry.md) (late extension confirmation and refund)

## Flow

1. Parking creates an order and calls this API to initialize a PSP transaction.
2. Parking sends the buyer's browser to the returned `paymentUrl`, where the buyer chooses a payment method.
3. The PSP reports the final status to parking by a signed webhook, and sends the browser back to parking's return URLs. Both are in [PSP → Parking](psp-parking.md).

This document defines the transaction statuses and conventions that both contracts use. The status query supports spec special cases 2 and 5. Refund request and outcome contracts are defined below and in [PSP → Parking](psp-parking.md).

## Responsibilities

PSP:

1. Store each client's configuration (client portal, or seed data until the portal exists): business data (name, PIB, bank merchant data), subscribed payment methods, and the webhook and return URLs ([PSP → Parking](psp-parking.md)). None of it is sent with a transaction (spec Table 1 notes a and b).
2. Issue the client's API key, show it once, and let the client regenerate it. Store it only as a SHA-256 hash ([ADR 0027](../decisions/0027-parking-psp-authentication.md)).
3. Authenticate every call to this API by its API key. The key alone identifies the client.
4. Initialize transactions idempotently on (client, `merchantOrderId`). Amount and currency are fixed at creation.
5. Serve the payment page at `paymentUrl`: show the client's name, the amount and currency (not editable) and the client's active subscribed methods, then hand off to the chosen method.
6. Refuse a payment method choice after `expiresAt`, and reach a final status for every transaction it created ([Payment deadline](#payment-deadline)).

Parking:

1. Generate a random `merchantOrderId` (UUID) per order, and persist the order before calling the PSP.
2. Retry initialization only with the same `merchantOrderId`, `amount`, `currency` and `merchantTimestamp`.
3. Send the buyer's browser to `paymentUrl` unchanged.
4. Keep the API key in an environment variable only (`PSP_API_KEY`), and never log it.

## Configuration exchanged once per client

| Value | Issued by | Kept by parking as |
| --- | --- | --- |
| API key | PSP | env `PSP_API_KEY` |
| PSP base URL (server to server) | PSP | env `PSP_BASE_URL`, default `http://payment-processor-backend:8083` |
| Business data (name, PIB, bank merchant data) | Parking's operator | Not kept by parking. It lives only in the PSP's client configuration, and parking never sends it. |

The webhook secret and the webhook and return URLs are in [PSP → Parking](psp-parking.md#configuration-exchanged-once-per-client).

Server-to-server URLs use Docker service names. Browser URLs use published `localhost` ports. Production uses HTTPS for all of them (PCI DSS req. 4, [ADR 0014](../decisions/0014-pci-dss-scope-per-system.md)).

## Common conventions

These apply to this contract and to [PSP → Parking](psp-parking.md).

- JSON, UTF-8. Field names are camelCase.
- Times are ISO-8601 instants. Senders use UTC with `Z`; fractional seconds may be present. Receivers accept any ISO-8601 instant.
- Money is `amount` (decimal string) + `currency` (ISO 4217 alpha-3, uppercase). Senders write the amount with exactly the currency's minor-unit digits (`"300.00"` RSD, `"300"` JPY). Receivers compare amounts by numeric value.
- Errors use `{ "code": <HTTP status>, "message": "...", "errors": { "<field>": "<message>" } }`. `errors` is empty unless validation failed. Consumers branch on the HTTP status only, never on the message.
- Changes are additive (new optional fields, new endpoints). Receivers ignore unknown JSON fields. Anything else needs both owners' agreement and a note in the PR. New enum values or event types are breaking: they are sent only after a contract lists them.

## Authentication

```http
Authorization: Bearer <apiKey>
```

- Format: `psp_sk_` + 32 random bytes from `SecureRandom`, base64url without padding (50 characters). Parking treats the key as an opaque string.
- The PSP stores the lowercase hex SHA-256 of the full key string (UTF-8) and finds the client by that hash. A random 256-bit key can't be brute-forced from its hash, so a slow password hash isn't needed ([ADR 0027](../decisions/0027-parking-psp-authentication.md)).
- No merchant ID is sent: the key identifies the client. This covers Table 1's `MERCHANT_ID` and `MERCHANT_PASSWORD / API_KEY`.
- A missing, malformed, unknown or regenerated key gets 401, with the same body in every case. An inactive client gets 403.
- Requests are not signed. TLS protects the key and the request in transit.

## Endpoints

### `POST /api/merchant/transactions`

Creates a transaction for one merchant order and returns the URL of the PSP payment page. Idempotent: yes, on (client, `merchantOrderId`).

Request:

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `merchantOrderId` | string | yes | 1–64 characters `[A-Za-z0-9_-]`. Generated randomly by the merchant, unique per merchant. Parking sends a UUID. |
| `amount` | decimal string | yes | Positive, at most the currency's minor-unit digits |
| `currency` | string | yes | ISO 4217 alpha-3 code |
| `merchantTimestamp` | ISO-8601 instant | yes | When the merchant created the order. Stored for audit and reconciliation. Not checked for age, because retries resend the original value. |

Response: `201 Created` for a new transaction. `200 OK` for a repeated request with the same `amount` and `currency`. In that case the PSP returns the stored transaction and keeps the stored `merchantTimestamp`, even if the request carries a different one.

| Field | Type | Description |
| --- | --- | --- |
| `pspTransactionId` | string | The PSP's transaction ID, opaque, at most 64 characters |
| `merchantOrderId` | string | As sent |
| `status` | string | Current status, see [Statuses](#statuses). `CREATED` for a new transaction. |
| `amount` | decimal string | Stored amount |
| `currency` | string | Stored currency |
| `paymentUrl` | string or null | Absolute URL of the PSP payment page, on the PSP's browser origin (dev: `http://localhost:5173/...`). Contains an unguessable token. While the transaction is `CREATED` or `PENDING`, every repeated request gets the same value. `null` once the status is final. |
| `expiresAt` | ISO-8601 instant | Deadline to choose a payment method, see [Payment deadline](#payment-deadline) |

Errors:

| Status | When | Parking's handling |
| --- | --- | --- |
| 400 | Invalid fields or an unsupported currency (`errors` per field) | 500 to the user, ERROR log. A bug or misconfiguration, so retrying won't help. |
| 401 | Missing or invalid API key | 500 to the user, ERROR log |
| 403 | The client is inactive | 500 to the user, ERROR log |
| 409 | The `merchantOrderId` exists with a different `amount` or `currency` | 500 to the user, ERROR log. Parking never changes a stored amount, so this means a bug. |
| 429 | Too many requests from this client. `Retry-After` (seconds) may be set. | 503 to the user. A retry reuses the same `merchantOrderId`. |
| 5xx, timeout, connection error | The PSP is down or slow | 503 to the user. A retry reuses the same `merchantOrderId`. |

Rules for the PSP:

- **Concurrent first requests** with one `merchantOrderId`: a DB unique constraint on (client, `merchantOrderId`) decides. The loser returns the winner's transaction ([ADR 0003](../decisions/0003-idempotent-transaction-init.md)).
- **No downstream calls:** initialization doesn't call the bank or any payment method. That happens only after the buyer chooses one. It responds within 2 seconds under normal load.
- **No active payment method** can't happen: the PSP always keeps at least one active (spec, "Payment Service Provider").

### `POST /api/merchant/transactions/{merchantOrderId}/refund`

Requests one full refund for the stored transaction. It is idempotent on the merchant's `merchantOrderId`; the amount and currency always come from the PSP's stored transaction and cannot be supplied or changed by the caller. The request has no body.

The PSP accepts only `SUCCESS` transactions with a bank-backed `CARD` or `QR` payment and a stored, reserved bank transaction. It persists one refund intent, then calls the Bank's existing idempotent `POST /api/bank/payments/{globalTransactionId}/reversal` outside the database transaction. A confirmed reversal marks the refund complete and queues a signed `REFUND/REFUNDED` event to Parking; retries and bank callbacks are deduplicated. Other payment-method plugins do not exist yet and are not implied by this contract.

Response: `202 Accepted` with the stored asynchronous state. A repeated request returns the same state and never creates another reversal.

| Field | Type | Description |
| --- | --- | --- |
| `merchantOrderId` | string | The stored order identifier |
| `status` | string | `PENDING` until reversal confirmation, then `REFUNDED` |

Errors:

| Status | When | Parking's handling |
| --- | --- | --- |
| 401 | Missing or invalid API key | Treat as a configuration error; retain the refund intent and alert |
| 404 | No transaction for this merchant and `merchantOrderId` | Retain intent and alert; do not retry indefinitely |
| 409 | Transaction is not `SUCCESS`, has no reserved bank payment, uses a method without a bank reversal handler, or a previous refund needs review | Mark the refund request failed and alert for review |
| 429, 5xx, timeout, connection error | PSP unavailable or the outcome is unknown | Retry the same `merchantOrderId`; the PSP and Bank make the repeated request idempotent |

The PSP authenticates this request with the merchant API key described in [Authentication](#authentication). Parking performs no outbound call while holding a database transaction.

A confirmed bank reversal is reported only as the signed `REFUND/REFUNDED` event. If the Bank definitively rejects a reversal, the PSP marks its refund intent `FAILED`; a repeated request returns `409`, Parking marks its own retry intent failed and alerts for manual review. The parking order stays `REFUND_PENDING` until a confirmed reversal is received; no false `REFUNDED` event is sent.

## Statuses

The PSP's transaction statuses, as returned here and delivered by [webhook](psp-parking.md#statuses-delivered):

| Status | Meaning | Final |
| --- | --- | --- |
| `CREATED` | Initialized. The buyer hasn't chosen a method yet. | no |
| `PENDING` | The buyer chose a method and the payment is in progress | no |
| `SUCCESS` | The funds are confirmed | yes |
| `FAILED` | The payment was declined (invalid card data, insufficient funds, PayPal declined), or the buyer cancelled on the PSP page | yes |
| `ERROR` | A technical failure prevented the payment (e.g. the bank rejected the PSP's request) | yes |
| `EXPIRED` | No method was chosen by `expiresAt`, or the chosen method's form expired unused | yes |

Transitions: `CREATED → PENDING`, and `CREATED | PENDING → SUCCESS | FAILED | ERROR | EXPIRED`.

One exception: funds confirmed after a failure was already reported. See [Money after a failure](psp-parking.md#statuses-delivered).

## Payment deadline

- The PSP sets `expiresAt` when it creates the transaction, from its configuration: default 15 minutes, **at most 30 minutes** after creation.
- The buyer can choose a payment method only until `expiresAt`. After that the payment page refuses, and a transaction still `CREATED` becomes `EXPIRED` and is notified.
- Once a method is chosen (`PENDING`), that method's own limit applies: the bank form's TTL, the PayPal approval, the crypto confirmation window. So the final status can arrive after `expiresAt`. Each method's limit must be finite, so that every transaction reaches a final status and is notified.
- Parking relies on these bounds. A price is fixed when the order is created ([ADR 0011](../decisions/0011-parking-pricing.md)), and parking has no timeout of its own for a transaction the PSP acknowledged ([ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md)). `expiresAt` plus the method's limit is therefore the longest possible time between quote and payment.

## Timeouts, retries, failure handling

- Parking uses a 2-second connect timeout and a 5-second read timeout. It makes the call outside any DB transaction.
- On a timeout, a connection error, a 5xx or a 429, the outcome is unknown: the PSP may have created the transaction.
  - Parking keeps the order and returns 503 to the user.
  - Parking retries only when the user retries, always with the same `merchantOrderId`. The PSP answers the retry with the existing transaction.
- An order whose initialization never succeeded is cancelled by parking after 15 minutes ([ADR 0010](../decisions/0010-parking-session-and-order-lifecycle.md)). The buyer never received a `paymentUrl` for it.
  - If the PSP did create the transaction, it expires it at `expiresAt`.
  - The resulting `EXPIRED` webhook finds the order already cancelled, and parking ignores it with 200.

## Security notes

- Neither side logs the API key or the `Authorization` header. Log `merchantOrderId`, `pspTransactionId` and statuses instead.
- `merchantOrderId` is random, so another client's or user's order can't be guessed.
- The payment page shows the stored amount and currency. Neither the buyer nor the merchant can change them after initialization.

## Example

```http
POST /api/merchant/transactions HTTP/1.1
Host: payment-processor-backend:8083
Authorization: Bearer psp_sk_<43 base64url characters>
Content-Type: application/json

{"merchantOrderId":"3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f","amount":"300.00","currency":"RSD","merchantTimestamp":"2026-12-05T12:00:00Z"}
```

```http
HTTP/1.1 201 Created
Content-Type: application/json

{"pspTransactionId":"9b1e4f2a-7c3d-4e5f-8a6b-1c2d3e4f5a6b","merchantOrderId":"3f2c9a6e-8d1b-4c3e-9f4a-2b7d5e1c0a9f","status":"CREATED","amount":"300.00","currency":"RSD","paymentUrl":"http://localhost:5173/pay/Qm9Zr6kX0sT1uV2wY3zA4bC5dE6fG7hI8jK9lM0nO1p","expiresAt":"2026-12-05T12:15:00Z"}
```

## Get order payment status

`GET /api/merchant/transactions/{merchantOrderId}` uses the same Bearer API key as initialization.
Only the owning merchant can read the transaction. Unknown or foreign orders return 404.
Successful reads return 200 with `merchantOrderId`, `pspTransactionId`, `status`, `amount`
(JSON decimal), `currency` and `occurredAt` (ISO instant). For bank success it is the bank's
reservation time when supplied, otherwise the PSP's recorded transition time. The amount is
in the order's original currency. The response is no-store.

Parking periodically queries open orders and applies final results through the same locked
lifecycle used by webhooks. Missing, unavailable and nonfinal responses leave the order open
for retry, subject to the existing abandoned CREATED order policy. Redirects only display state.
