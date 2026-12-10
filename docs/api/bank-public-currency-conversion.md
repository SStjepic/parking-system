# Public caller → Bank: Currency conversion API

- **Provider:** Bank
- **Consumer(s):** public callers
- **Status:** Implemented
- **Owners:** student 2

## Authentication

No authentication is required. The endpoint only calculates an indicative conversion and does not create or modify a bank transaction or account balance. Browser callers must still use an origin allowed by the Bank CORS configuration.

## Endpoints

### `POST /api/public/exchange/convert`

Converts a positive amount in a supported source currency to RSD using the Bank's current conversion rules. Idempotent: yes; the request has no side effects.

Request:

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `amount` | decimal string | yes | Positive amount with at most 13 integer and 6 fractional digits, and no precision beyond the source currency's ISO 4217 minor units. |
| `currency` | string | yes | ISO 4217 source currency code; supported values are `RSD`, `EUR`, `USD` and `CHF` (case-insensitive). |

Response `200`:

| Field | Type | Description |
| --- | --- | --- |
| `originalAmount` | decimal | Submitted amount. |
| `currency` | string | Normalized source currency code. |
| `rate` | decimal | RSD per one unit of source currency; `1` for RSD. |
| `amountRsd` | decimal | Converted amount, rounded to two decimal places using `HALF_UP`. |

Successful responses include `Cache-Control: no-store`; conversion is based on the rate available at request time and is informational, not a binding quote for a later transaction.

Errors:

| Status | When |
| --- | --- |
| `400` | Missing/invalid amount, unsupported currency, non-positive amount, or excess fractional precision. |
| `503` | A non-RSD rate is missing, stale or unusable. |

## Statuses and state transitions

No state is created or changed.

## Timeouts, retries, failure handling

The endpoint reads the latest rate stored by the Bank's scheduled rate refresh. Callers may retry after `503`; they should not treat a previous conversion as valid after the Bank's rate changes.

## Example

Request:

```json
{
  "amount": "10.00",
  "currency": "EUR"
}
```

Response:

```json
{
  "originalAmount": 10.00,
  "currency": "EUR",
  "rate": 117.50000000,
  "amountRsd": 1175.00
}
```