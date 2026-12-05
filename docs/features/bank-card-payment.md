# Bank card payments

- **Owner:** student 2
- **Systems:** Bank backend; PSP integration
- **Status:** In progress (payment backend is implemented; the browser card form and runnable seeded development setup are not)
- **Spec:** Bank system; KT1 card payment and payment form validation; security requirements for bank payment

## Scope

In:

- PSP-authenticated payment initialization, status lookup and reversal.
- Bank-hosted payment-form API, card validation, balance reservation and status callbacks.
- Merchant/customer/account/card test-data issuing, exchange-rate conversion and payment auditing.

Out:

- The React bank frontend is still the Vite scaffold; it has no payment-form route.
- QR/IPS NBS processing, the bank mobile app and customer/staff login or MFA.
- Settlement/crediting the seller: a successful card payment reserves the payer's RSD balance; it does not transfer funds to the payee account.

## Flow

1. The PSP calls `POST /api/bank/payments` with a signed request. The bank authenticates the merchant, checks the seller's tax ID and stores the payment amount, conversion rate and payee account.
2. The bank returns a one-time `paymentId` and `paymentUrl`. The default form TTL is 10 minutes.
3. The browser loads the payment form details from `GET /api/bank/pay/{paymentId}` and submits card data to `POST /api/bank/pay/{paymentId}/card`. These backend endpoints exist, but the bank frontend does not yet render or submit the form.
4. The bank validates the card and atomically reserves the converted amount. The transaction moves from `CREATED` to `RESERVED` on success or `FAILED` on decline. Unused forms expire as `EXPIRED`.
5. In the same database transaction as each reported status change, the bank stores a callback in its outbox. A background sender signs and retries the callback to the merchant's configured PSP URL.
6. The PSP can also query status or reverse a `RESERVED` payment. A reversal releases the reservation and reports `REVERSED`.

The system-to-system contracts are [PSP → Bank](../api/psp-bank.md) and [Bank → PSP](../api/bank-psp.md).

## Rules and validation

- PSP identity is authenticated with a per-merchant HMAC key. Init idempotency is enforced by `(merchant, STAN, PSP timestamp)`: the same request replays the original response, while different data for that key conflicts.
- Only `CARD` is supported by payment initialization. Amounts must be positive, use an allowed ISO currency (`RSD`, `EUR`, `USD`, `CHF`) and have no excess currency precision. Seller identity must resolve to an active business account.
- The bank converts the amount to RSD at initialization and stores the rate and rounded amount with the transaction. A later rate change cannot alter the reservation or reversal amount. Non-RSD payments require a fresh exchange rate (maximum age 24 hours); a middle-rate fallback applies the configured 2% margin.
- A PAN is normalized by removing spaces and hyphens, then checked for 16 digits, supported brand and Luhn checksum. Expiry must be usable `MM/YY`; the security code must be three digits; holder name is normalized and validated. The entered card must match the issued card, expiry, derived CVV and holder name.
- A syntactically valid card submission consumes the one allowed attempt even when the card is declined. Invalid form fields are rejected before the attempt is claimed.
- Transaction states are `CREATED → RESERVED | FAILED | EXPIRED` and `RESERVED → REVERSED`. `FAILED`, `EXPIRED` and `REVERSED` are final. Repeated reversal of an already reversed payment returns its existing status.
- The bank returns a coarse card failure (`CARD_DATA`) to the browser and PSP; detailed card-validation failure reasons are not exposed.

## Edge cases and special cases

| Case | Handling |
| --- | --- |
| Duplicate initialization | Same merchant, STAN and PSP timestamp plus same transaction data returns the stored transaction; mismatched data returns 409. A database unique constraint handles concurrent requests. |
| Stale or invalid PSP authentication | HMAC must be valid and `X-Timestamp` must be within 300 seconds; failures return 401. Inactive merchants return 403. |
| Expired or already-used payment form | The browser endpoints return 410. A scheduled job expires unused forms and reports the final state. |
| Invalid card data / insufficient funds | Invalid shape is a 400 validation response. A well-formed but declined card or insufficient balance is a 200 payment result with a coarse failure reason; no funds are reserved. |
| Concurrent submissions or debits | Conditional transaction claims and atomic account reservations prevent a form being paid twice or an account being over-reserved. |
| Callback recipient unavailable | The outbox retries non-2xx responses and transport failures with backoff, up to 10 attempts; the event then becomes `FAILED`. The PSP can query bank status. |
| FX rate missing or stale | Non-RSD initialization fails with 503; no transaction is created with an unlocked or stale rate. |
| Concurrent reversal | Conditional status transition releases the reservation once; repeated/concurrent calls return `REVERSED` when another call won. |

## Security

- PAN, expiry and CVV are submitted directly to the bank; the PSP and parking system must never receive them. PAN is encrypted with AES-GCM and separately keyed-hashed for lookup; only the last four digits are retained for display. See [ADR 0006](../decisions/0006-card-data-storage.md).
- PSP requests and callbacks use timestamped HMAC-SHA256 signatures and constant-time comparison. See [ADR 0015](../decisions/0015-timestamped-hmac-for-psp-bank.md). HMAC does not replace the required TLS transport.
- The random payment ID is a short-lived bearer capability. Payment responses use `Cache-Control: no-store`; card DTO stringification is redacted.
- Payment operations, authentication failures and callback outcomes are recorded in the bank audit table. Full payment request bodies and card values must not be logged.
- **Known gap:** the dev-only `DevDataSeeder#printTestCards` logs synthetic PAN and CVV values. This violates the no-card-data-in-logs rule even though the fixtures are fictional; PCI DSS 3.3/3.4 remain partial until this output is removed or otherwise made safe. Never use real card data in development.
- The PSP must pass a return URL from its server-side merchant configuration, not from browser input. The bank currently validates only HTTP(S), host, length and URI syntax; it does not enforce a merchant-specific host allowlist.
- PCI control status and code references are tracked in [pci-dss.md](../security/pci-dss.md).

## Configuration

The bank backend requires the following Base64-encoded 32-byte keys; none has a committed default:

| Property / environment variable | Purpose |
| --- | --- |
| `app.crypto.pan-encryption-key` / `CRYPTO_PAN_ENCRYPTION_KEY` | PAN encryption |
| `app.crypto.merchant-key-encryption-key` / `CRYPTO_MERCHANT_KEY_ENCRYPTION_KEY` | Merchant HMAC keys at rest |
| `app.crypto.totp-encryption-key` / `CRYPTO_TOTP_ENCRYPTION_KEY` | TOTP secrets |
| `app.crypto.pan-hash-key` / `CRYPTO_PAN_HASH_KEY` | PAN lookup hash |
| `app.crypto.cvv-key` / `CRYPTO_CVV_KEY` | CVV verification derivation |

`BANK_FORM_BASE_URL` defaults to `http://localhost:5171/pay`; `PAYMENT_TTL_MINUTES` defaults to 10. FX settings and callback retry/timeout settings are in `bank/backend/src/main/resources/application.properties`. The optional seeder requires the `dev` profile, `app.seed.enabled=true`, and `app.seed.*` PSP/merchant properties. Compose currently provides neither the crypto keys nor seed properties, so the bank stack is not ready for a seeded manual demo.

## How to try it locally

The backend tests use H2 in PostgreSQL mode, test fixtures and HTTP stubs; they do not call the PSP or a real exchange-rate service:

```sh
docker compose run --rm --no-deps bank-backend mvn -B test
```

There is not yet a manual browser payment flow: `bank/frontend/src/App.jsx` is only a placeholder, and the Compose bank service lacks the required development keys and seed configuration. Do not copy real secrets or card values into test configuration or logs.

## Tests

- Card rules and security: `card/CardInputValidatorTest`, `card/LuhnUtilTest`, `payment/CardPaymentServiceTest`, `crypto/EncryptionServiceTest`, `crypto/PanHashServiceTest`, `crypto/CvvServiceTest`, `crypto/PanMaskerTest`.
- Payment lifecycle, API and failures: `payment/PaymentInitServiceTest`, `payment/PaymentStatusServiceTest`, `payment/PaymentReversalServiceTest`, `payment/PaymentExpiryServiceTest`, `payment/PaymentControllerTest`, `payment/PayControllerTest`, `payment/PaymentReversalControllerTest`, `payment/PaymentStatusControllerTest`.
- Integration and concurrency: `payment/flow/CardPaymentFlowTest`, `payment/flow/PspSecurityFlowTest`, `payment/flow/PaymentConcurrencyFlowTest`, `payment/flow/CallbackEndToEndTest`.
- Supporting behavior: `auth/PspAuthenticationFilterTest`, `callback/service/CallbackDeliveryServiceTest`, `fx/CurrencyConversionServiceTest`, `fx/ExchangeRateRefreshServiceTest`, `issuing/CardIssuingServiceTest`, `audit/AuditServiceTest`.
- Known gap: no browser-level card-form test exists because that UI has not been implemented.