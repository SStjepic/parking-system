# Bank public currency conversion

- **Owner:** student 2
- **Systems:** Bank backend
- **Status:** Done
- **Spec:** Bank foreign-exchange rates and payment amount conversion

## Scope

In:

- Public, read-only conversion of a positive amount in a supported currency to RSD.
- Reuse of the same exchange-rate calculation used by Bank payment initialization.

Out:

- Conversion between two non-RSD currencies.
- Creating a transaction, changing an account balance or guaranteeing a rate for a future transaction.
- A frontend currency-converter page.

## Flow

1. A caller submits `POST /api/public/exchange/convert` with an amount and source currency; no login is required.
2. `PublicCurrencyConversionController` validates the request shape and delegates to `CurrencyConversionService`.
3. The service uses RSD rate `1`, or the latest fresh rate stored by the exchange-rate refresh job, and returns the original amount, normalized source currency, RSD rate and rounded RSD amount.
4. The response is marked `Cache-Control: no-store`. No transaction or account state is written.

See the [public conversion API contract](../api/bank-public-currency-conversion.md).

## Rules and validation

- Supported currencies are `RSD`, `EUR`, `USD` and `CHF`; currency codes are case-insensitive.
- Amount must be positive, have at most 13 integer and 6 fractional digits, and respect the source currency's ISO 4217 minor-unit precision.
- RSD is returned unchanged with an exchange rate of `1`.
- For a foreign currency, the service uses the latest stored Bank sell rate; if absent, it uses the middle rate plus the configured fallback margin. The rate is RSD per one unit of source currency.
- The non-RSD rate must be no older than `app.fx.max-rate-age` (24 hours by default). Missing, stale or unusable rates result in `503`.
- The converted result is rounded to two decimal places using `HALF_UP`.
- The returned value is indicative at request time. Payment initialization calculates and stores its own rate for that transaction.

## Edge cases and special cases

| Case | Handling |
| --- | --- |
| Non-positive, malformed or over-precision amount | Rejected with `400`. |
| Unsupported currency | Rejected with `400`. |
| Missing or stale non-RSD rate | Returns `503`; no external rate request is made in the request path. |
| RSD source currency | Returns the same amount at rate `1`, without requiring an exchange-rate row. |
| Repeated request | Safe to retry; it has no side effects, but the result may differ if the Bank rate changes. |

## Security

- The endpoint is intentionally unauthenticated and exposes only a calculated amount and public exchange-rate data.
- The route is explicitly permitted in `SecurityConfig`; all other routes remain subject to the existing deny-by-default rules.
- Responses are not cacheable. Browser access remains subject to the configured explicit CORS origin list; CORS is not opened to `*`.
- The endpoint does not accept or return card data, account identifiers or customer information.

## Configuration

Uses existing Bank FX settings in `bank/backend/src/main/resources/application.properties`, including `app.fx.allowed-currencies`, `app.fx.max-rate-age`, `app.fx.fallback-margin-percent` and the scheduled rate provider configuration. No new secret or environment variable is introduced.

## How to try it locally

Start the Bank backend and database, then submit a request:

```powershell
docker compose --profile bank up -d --wait bank-backend
Invoke-RestMethod -Method Post -Uri 'http://localhost:8081/api/public/exchange/convert' -ContentType 'application/json' -Body '{"amount":"10.00","currency":"EUR"}'
```

The result includes the original amount, currency, rate and RSD amount. If a current EUR rate is not available, the API responds with `503`; check the Bank backend's exchange-rate refresh configuration and status.

## Tests

- `foreign/exchange/controller/PublicCurrencyConversionControllerTest` covers anonymous access, conversion, RSD identity conversion, validation and missing rates.
- `fx/CurrencyConversionServiceTest` covers rate selection, precision, rounding, rate freshness and supported currencies.

Run the targeted test or full Bank backend suite:

```powershell
docker compose run --rm --no-deps bank-backend mvn -B test '-Dtest=PublicCurrencyConversionControllerTest,CurrencyConversionServiceTest'
docker compose run --rm --no-deps bank-backend mvn -B test
```