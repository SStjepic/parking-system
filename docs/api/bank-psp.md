# Bank → PSP: payment status callback

- **Provider:** Bank
- **Consumer(s):** PSP
- **Status:** Bank sender implemented; PSP callback receiver implemented. Delivery of the final PSP status to merchant clients is pending.
- **Owners:** PSP: student 1 (confirm); Bank: student 2

The Bank sender and PSP receiver are implemented. The PSP must still deliver the
resulting final status to each merchant through its merchant webhook outbox.

## Authentication

The bank sends `X-Merchant-Id`, `X-Timestamp` (Unix epoch seconds), `X-Signature` (lowercase hex HMAC-SHA256) and `X-Event-Id`. The signature uses the PSP's shared per-PSP HMAC key and covers `timestamp + "\nPOST\n" + raw callback path and query + "\n" + exact UTF-8 body`. The PSP must verify signatures in constant time and reject stale timestamps; it should use the same 300-second window as the Bank API. `X-Event-Id` is also present as JSON `eventId` and is the deduplication key.

## Endpoints

### `POST {merchant.callbackUrl}`

Notify the PSP when a bank transaction reaches a reportable status. The destination URL is the PSP integration's callback configuration stored by the bank, including its path and optional query string. Idempotent at the consumer on `eventId`; the sender may retry the same event.

Request:

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `eventId` | string | yes | Unique event identifier; equal to `X-Event-Id` |
| `merchantId` | string | yes | PSP merchant identifier |
| `stan` | string | yes | PSP transaction reference |
| `pspTimestamp` | ISO-8601 instant | yes | PSP transaction timestamp |
| `status` | string | yes | `RESERVED`, `FAILED`, `EXPIRED` or `REVERSED` |
| `globalTransactionId` | string or null | yes | Bank transaction reference when reserved |
| `acquirerTimestamp` | ISO-8601 instant or null | yes | Bank processing time when reserved |
| `amount` | decimal string | yes | Original payment amount |
| `currency` | string | yes | Original ISO currency |
| `amountRsd` | decimal string | yes | Locked RSD reservation amount |
| `failureReason` | string or null | yes | Coarse reason; e.g. `INVALID_CARD_DATA`, `INSUFFICIENT_FUNDS`, `FORM_EXPIRED`, `INTERNAL_ERROR` |

Response: any `2xx` acknowledges delivery. The receiver must deduplicate repeated `eventId` values and not repeat side effects.

Errors:

| Status | When |
| --- | --- |
| Non-2xx | The bank retains the event and retries; a 3xx is not followed |
| Timeout / connection failure | The bank retains the event and retries |

## Statuses and state transitions

- `RESERVED`: bank validated the card and reserved the payer's RSD funds; this is the successful payment outcome for the PSP to map into its own status model.
- `FAILED`: the card payment failed; use `failureReason` only at its coarse level.
- `EXPIRED`: an unused payment form expired.
- `REVERSED`: a previously reserved amount was released.

The bank does not send `CREATED` callbacks. A reversal is a separate event with a new `eventId` and the same `globalTransactionId`.

## Timeouts, retries, failure handling

- The bank commits callback intent to a transactional outbox with the transaction state change, then sends outside the database transaction.
- The bank uses a 5-second connect/request timeout, does not follow redirects, polls every 2 seconds after a 10-second initial delay, and retries with backoff up to 10 attempts. After the limit, the outbox event becomes `FAILED`; the PSP can query bank status using the PSP → Bank status endpoint.
- Treat callbacks as at-least-once. Persist/deduplicate `eventId` before applying changes and verify merchant, STAN, timestamp, amount and currency against the PSP's stored transaction.
- The Bank implementation currently uses the merchant's configured callback URL as-is. The PSP must configure a reachable HTTPS endpoint; HMAC authenticates the message but does not encrypt it.

## Example

Headers:

```text
Content-Type: application/json
X-Merchant-Id: psp-demo
X-Timestamp: <unix-epoch-seconds>
X-Signature: <lowercase-hex-hmac-sha256>
X-Event-Id: <event-id>
```

Body:

```json
{
  "eventId": "<event-id>",
  "merchantId": "psp-demo",
  "stan": "order-42",
  "pspTimestamp": "2026-12-05T12:00:00Z",
  "status": "RESERVED",
  "globalTransactionId": "<bank-global-transaction-id>",
  "acquirerTimestamp": "2026-12-05T12:00:03Z",
  "amount": "250.00",
  "currency": "RSD",
  "amountRsd": "250.00",
  "failureReason": null
}
```