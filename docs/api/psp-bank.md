# PSP → Bank: payment API

- **Provider:** Bank
- **Consumer(s):** PSP
- **Status:** Implemented
- **Owners:** Bank: student 2; PSP: student 1 (confirm for payment integration)

The Bank-side contract is implemented under `bank/backend/.../payment/controller/PaymentController.java`. The PSP-side integration is not yet verified. `CARD` and `QR` are supported. QR uses the same initialization, signed status query, reversal and callback lifecycle; see [IPS and mobile API](bank-ips.md).

## Authentication

Every request under `/api/bank/payments` requires these headers:

| Header | Value |
| --- | --- |
| `X-Merchant-Id` | Bank-issued identifier for the PSP's integration identity (one per PSP) |
| `X-Timestamp` | Unix epoch seconds |
| `X-Signature` | Lowercase hex HMAC-SHA256 |

The signature covers UTF-8 bytes of `timestamp + "\n" + HTTP method + "\n" + raw path and query + "\n" + exact request body`. GET requests sign an empty body. The timestamp must be within 300 seconds of the bank clock. The bank compares signatures in constant time and scopes transactions to the authenticated PSP identity. The PSP-specific 32-byte HMAC key is encrypted at rest by the bank.

The authenticated identity represents the PSP, not a seller. The PSP may send a different `sellerTaxId` for each payment; under the current Bank policy every registered business with an RSD account is eligible for every PSP, without a PSP-to-seller allowlist.

## Endpoints

### `POST /api/bank/payments`

Create a bank payment form. Idempotent on authenticated merchant + `stan` + `pspTimestamp`.

Request:

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `merchantId` | string | yes | Must match `X-Merchant-Id` |
| `sellerTaxId` | string | yes | PIB of the registered business receiving this payment; independent of the authenticated PSP identity |
| `amount` | decimal string | yes | Positive amount; up to 13 integer and 6 fractional digits before currency-scale validation |
| `currency` | string | yes | ISO 4217 code; bank configuration currently allows RSD, EUR, USD and CHF |
| `stan` | string | yes | 1–32 letters, digits, `_` or `-` |
| `pspTimestamp` | ISO-8601 instant | yes | PSP transaction timestamp; part of the idempotency key |
| `method` | string | yes | `CARD` or `QR` |
| `returnUrl` | absolute URL | yes | HTTP(S), with host, no user-info or fragment; PSP must source it from server-side merchant configuration |

Response `201` for a new form, `200` for an identical replay:

| Field | Type | Description |
| --- | --- | --- |
| `paymentId` | string | Opaque one-time form identifier |
| `paymentUrl` | string | Bank-hosted form URL |
| `status` | string | Initially `CREATED` |
| `expiresAt` | ISO-8601 instant | Form expiry time |
| `amount` | decimal string | Original amount |
| `currency` | string | Original ISO currency |
| `amountRsd` | decimal string | Locked amount to reserve, rounded to two places |
| `exchangeRate` | decimal string | Rate locked at initialization |

Errors:

| Status | When |
| --- | --- |
| 400 | Invalid fields, unsupported method/currency, invalid seller/tax ID, or return URL |
| 401 | Missing/invalid signature, unknown merchant, or stale timestamp |
| 403 | Authenticated merchant is inactive |
| 409 | Idempotency key already exists with different transaction data |
| 413 | Signed request body exceeds the configured size limit |
| 503 | Required non-RSD exchange rate is unavailable or stale |

### `GET /api/bank/payments/status?merchantId={id}&stan={stan}&pspTimestamp={instant}`

Return the bank's transaction status. Idempotent; still requires a signature over the exact request target including query string.

Response `200`:

| Field | Type | Description |
| --- | --- | --- |
| `merchantId` | string | Authenticated PSP integration identity |
| `stan` | string | PSP transaction reference |
| `pspTimestamp` | ISO-8601 instant | PSP transaction timestamp |
| `status` | string | `CREATED`, `RESERVED`, `FAILED`, `EXPIRED` or `REVERSED` |
| `globalTransactionId` | string or null | Present after successful reservation |
| `acquirerTimestamp` | ISO-8601 instant or null | Bank processing time when reserved |
| `amount` | decimal string | Original amount |
| `currency` | string | Original currency |
| `amountRsd` | decimal string | Locked RSD amount |
| `failureReason` | string or null | Coarse reason; detailed card data failures map to `INVALID_CARD_DATA` |

Errors: `400` invalid query values; `401` authentication failure; `403` inactive merchant; `404` unknown or other merchant's transaction.

### `POST /api/bank/payments/{globalTransactionId}/reversal`

Reverse a reserved payment and release its reservation. Idempotent for a payment already in `REVERSED`.

Request body is optional:

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `reason` | string | no | Up to 64 ASCII letters, digits, spaces, `_`, `.`, or `-` |

Response `200`: the same fields as the status response, with status `REVERSED`.

Errors: `400` invalid reason; `401` authentication failure; `403` inactive merchant; `404` unknown or other merchant's transaction; `409` transaction is not currently `RESERVED`.

## Statuses and state transitions

`CREATED → RESERVED | FAILED | EXPIRED`; `RESERVED → REVERSED`. `FAILED`, `EXPIRED` and `REVERSED` are final. `RESERVED` means the payer's funds are reserved, not settled or credited to the seller.

## Timeouts, retries, failure handling

- Retry initialization with the same merchant, STAN and PSP timestamp after an ambiguous response. Reuse the same payload; different data for the key returns 409.
- Query status when a callback has not arrived. Status lookup does not depend on the browser redirect.
- A reversal releases funds only once. Do not retry with a different global transaction ID if the response is ambiguous; query status first.
- Bank HTTP error bodies use `{code, message, errors}`. HMAC request authentication does not encrypt traffic; the deployment must use TLS.

## Example

Request body (signed headers omitted):

```json
{
  "merchantId": "MRC-PSP-DEMO",
  "sellerTaxId": "123456789",
  "amount": "250.00",
  "currency": "RSD",
  "stan": "order-42",
  "pspTimestamp": "2026-12-05T12:00:00Z",
  "method": "CARD",
  "returnUrl": "https://merchant.example/payment/return"
}
```

Response:

```json
{
  "paymentId": "<opaque-payment-id>",
  "paymentUrl": "http://localhost:5171/pay/<opaque-payment-id>",
  "status": "CREATED",
  "expiresAt": "2026-12-05T12:10:00Z",
  "amount": "250.00",
  "currency": "RSD",
  "amountRsd": "250.00",
  "exchangeRate": "1.00000000"
}
```
### Status used for reconciliation

The signed status response includes `persistedStatus` in addition to `status`.
The display status can report an expired form before the bank has finalized it.
The PSP applies only persisted `RESERVED`, `FAILED` or `EXPIRED` through the
existing bank result processor. Status queries sign the exact path and query sent.
