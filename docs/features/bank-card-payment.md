# Bank card payments

- **Owner:** student 2
- **Systems:** Bank backend and frontend; PSP integration
- **Status:** In progress
- **Spec:** Bank system; KT1 card payment and payment form validation; security requirements for bank payment

The Bank payment API and browser card form are implemented. The PSP callback receiver for Bank events is implemented; conversion of those events into PSP-to-merchant notifications is still pending.

## Scope

In:

- PSP-authenticated payment initialization, status lookup and reversal.
- Bank-hosted payment-form UI and API, card validation, balance reservation and status callbacks.
- Merchant/customer/account/card test-data issuing, exchange-rate conversion and payment auditing.

Out:

- QR/IPS NBS processing, the bank mobile app and customer/staff login or MFA.
- Settlement/crediting the seller: a successful card payment reserves the payer's RSD balance; it does not transfer funds to the payee account.

## Flow

1. The PSP calls `POST /api/bank/payments` with a signed request. The bank authenticates the merchant, checks the seller's tax ID and stores the payment amount, conversion rate and payee account.
2. The bank returns a one-time `paymentId` and `paymentUrl`. The default form TTL is 10 minutes.
3. The browser opens `http://localhost:5171/pay/{paymentId}`. The React page fetches `GET /api/bank/pay/{paymentId}`, then displays seller, amount, exchange-rate details (for non-RSD), accepted card brands and remaining time.
4. The payer enters card details. The UI masks input and validates the PAN, expiry, CVV and holder name for immediate feedback; the bank repeats authoritative validation through `POST /api/bank/pay/{paymentId}/card` and atomically reserves the converted amount. The transaction moves from `CREATED` to `RESERVED` on success or `FAILED` on decline. Unused forms expire as `EXPIRED`.
5. The result page shows success/failure and offers a manual return action; it automatically redirects to the configured return URL after 10 seconds when the URL is HTTP(S) without embedded credentials.
6. In the same database transaction as each reported status change, the bank stores a callback in its outbox. A background sender signs and retries the callback to the merchant's configured PSP URL.
7. The PSP can also query status or reverse a `RESERVED` payment. A reversal releases the reservation and reports `REVERSED`.

The system-to-system contracts are [PSP → Bank](../api/psp-bank.md) and [Bank → PSP](../api/bank-psp.md).

## Rules and validation

- PSP identity is authenticated with one per-PSP HMAC key. Init idempotency is enforced by `(PSP, STAN, PSP timestamp)`: the same request replays the original response, while different data for that key conflicts.
- `CARD` and `QR` are supported by payment initialization; the card endpoint only accepts `CARD`. See [IPS payments](bank-ips.md). Amounts must be positive, use an allowed ISO currency (`RSD`, `EUR`, `USD`, `CHF`) and have no excess currency precision. The seller tax ID must resolve to a `BUSINESS` customer with an account; the authenticated PSP must be active. A PSP may currently use its credentials for any registered business seller.
- The bank converts the amount to RSD at initialization and stores the rate and rounded amount with the transaction. A later rate change cannot alter the reservation or reversal amount. Non-RSD payments require a fresh exchange rate (maximum age 24 hours); a middle-rate fallback applies the configured 2% margin.
- The same bank conversion rules are available as a public, read-only calculator at `POST /api/public/exchange/convert`; its result is indicative and does not reserve a rate for a future payment.
- A PAN is normalized by removing spaces and hyphens, then checked for 16 digits, supported brand and Luhn checksum. Expiry must be usable `MM/YY`; the security code must be three digits; holder name is normalized and validated. The entered card must match the issued card, expiry, derived CVV and holder name.
- A syntactically valid card submission consumes the one allowed attempt even when the card is declined. Invalid form fields are rejected before the attempt is claimed.
- Browser validation and masks are usability controls only; the backend remains authoritative. The frontend API client uses same-origin `/api` requests, omits credentials/referrer, disables caching, and times out after 15 seconds.
- A network error after card submission can leave the outcome unknown. The UI does not automatically resubmit; the payer returns to the merchant to check payment status.
- Transaction states are `CREATED → RESERVED | FAILED | EXPIRED` and `RESERVED → REVERSED`. `FAILED`, `EXPIRED` and `REVERSED` are final. Repeated reversal of an already reversed payment returns its existing status.
- The bank returns a coarse card failure (`CARD_DATA`) to the browser and `INVALID_CARD_DATA` to the PSP; detailed card-validation failure reasons are not exposed.

## Edge cases and special cases

| Case | Handling |
| --- | --- |
| 1. Amount changes during payment | The bank stores the original amount, currency and RSD conversion at init; later status/callback and reversal use that same transaction. |
| 2. Peer unavailable | An unavailable or stale FX rate fails init with 503. PSP callback failures are retried by the bank outbox, up to 10 attempts. |
| 3. User abandons payment | The short-lived form expires; the scheduled job closes unused transactions as `EXPIRED` and queues a callback. |
| 4. Double payment | Init is idempotent on merchant/STAN/timestamp; the form attempt is claimed once. Database constraints and conditional updates cover concurrent retries. |
| 5. Delayed confirmation | PSP can query bank status independently of callback delivery; the bank retries callbacks. The PSP callback receiver is implemented. Merchant webhook delivery remains pending. |
| 6. Concurrent parking extension | Out of scope for the Bank card-payment feature; parking owns session-extension locking and state rules. |
| 7. Extension confirmed after session expiry | Out of scope for the Bank; the parking/PSP flow must request a reversal when its rules require it. The bank only reverses a currently `RESERVED` transaction. |
| 8. Concurrent payments on one account | Conditional account reservation prevents the sum of concurrent payments from exceeding the available balance; verified by `PaymentConcurrencyFlowTest`. |

## Security

- PAN, expiry and CVV are submitted directly to the bank; the PSP and parking system must never receive them. PAN is encrypted with AES-GCM and separately keyed-hashed for lookup; only the last four digits are retained for display. See [ADR 0006](../decisions/0006-card-data-storage.md).
- PSP requests and callbacks use timestamped HMAC-SHA256 signatures and constant-time comparison. See [ADR 0015](../decisions/0015-timestamped-hmac-for-psp-bank.md). HMAC does not replace the required TLS transport.
- The random payment ID is a short-lived bearer capability. Payment responses use `Cache-Control: no-store`; card DTO stringification is redacted.
- Payment operations, authentication failures and callback outcomes are recorded in the bank audit table. Full payment request bodies and card values must not be logged.
- The development seeder does not print card data. `SensitivePaymentRequestLogFilter` logs only a fixed operation label, HTTP status and duration for card-payment and issuance endpoints; it does not read or log bodies, headers, query strings, response bodies or resource IDs. Never use real card data in development.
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
| `app.crypto.customer-pii-encryption-key` / `CRYPTO_CUSTOMER_PII_ENCRYPTION_KEY` | JMBG and identity-document encryption |
| `app.crypto.customer-pii-hash-key` / `CRYPTO_CUSTOMER_PII_HASH_KEY` | Keyed JMBG uniqueness digest |
| `app.crypto.customer-totp-encryption-key` / `CRYPTO_CUSTOMER_TOTP_ENCRYPTION_KEY` | Customer TOTP secret encryption |

All eight crypto keys must be distinct. `CUSTOMER_JWT_SECRET` must also be set separately from `JWT_SECRET`. `BANK_FORM_BASE_URL` defaults to `http://localhost:5171/pay`; `PAYMENT_TTL_MINUTES` defaults to 10. FX settings and callback retry/timeout settings are in `bank/backend/src/main/resources/application.properties`. The optional seeder requires the `dev` profile, `app.seed.enabled=true`, and `app.seed.*` properties: `app.seed.psp.{name,tax-id,merchant-id,hmac-key,callback-url}`, `app.seed.parking.{name,tax-id}` and `app.seed.webshop.{name,tax-id}`. The PSP seed HMAC key is Base64-encoded; the helper's `PSP_KEY` must be the corresponding 32-byte value. Compose forwards the crypto and JWT variables but does not set secret values or seed properties, so the bank stack is not ready for a seeded manual demo by default.

## How to try it locally

The backend tests use H2 in PostgreSQL mode, test fixtures and HTTP stubs; they do not call the PSP or a real exchange-rate service:

```sh
docker compose run --rm --no-deps bank-backend mvn -B test
```

For a manual run, first configure the Bank backend with local-only crypto/JWT keys and seed properties (Compose forwards the variables but does not provide their values), including `app.seed.enabled=true`. Since the seeder no longer prints cards, issue a card to the `rich@dev.local` account through the employee portal and retain the one-time response for this test. Then start the Bank profile and use Bash from the repository root:

```bash
docker compose --profile bank up --build --wait
source bank/scripts/dev-api.sh
card_payment_flow
```

This initializes a RSD 250 payment, fetches the bank form details, prompts without echo for the fictional card PAN/expiry/CVV, submits the card for `rich@dev.local`, and queries status. The function sets `PAYMENT_ID`, `PAYMENT_URL`, `STAN` and, on success, `GLOBAL_TRANSACTION_ID`; use `reverse_payment "$GLOBAL_TRANSACTION_ID"` to release the reservation. Other helpers are `new_payment`, `payment_form`, `card_payload`, `pay_card`, `payment_status` and `payment_url`. `BANK_URL` is restricted to localhost; `PSP_ID`, `PSP_KEY` and `SELLER_TAX_ID` must match the local seed. The helper does not read Docker logs, and clears its payload after submission; use only fictional details from the one-time issuance response.

For a browser test, use `payment_url` instead of `card_payment_flow`, open the printed URL at `http://localhost:5171/pay/{paymentId}`, and submit the fictional card whose one-time details were obtained during employee issuance. The default return URL is `http://localhost:5173/payments/return`; the result page remains usable through its manual continue button if that PSP URL is unavailable. PAN/CVV are not emitted in application logs; never use real secrets or card values in test configuration or logs.

## Tests

- Card rules and security: `card/CardInputValidatorTest`, `card/CardBrandDetectorTest`, `card/CardExpiryTest`, `card/CardHolderNameTest`, `card/LuhnUtilTest`, `payment/CardPaymentServiceTest`, `payment/ReturnUrlValidatorTest`, `crypto/EncryptionServiceTest`, `crypto/PanHashServiceTest`, `crypto/CvvServiceTest`, `crypto/PanMaskerTest`.
- Payment lifecycle, API and failures: `payment/PaymentInitServiceTest`, `payment/PaymentStatusServiceTest`, `payment/PaymentReversalServiceTest`, `payment/PaymentExpiryServiceTest`, `payment/PaymentControllerTest`, `payment/PayControllerTest`, `payment/PaymentReversalControllerTest`, `payment/PaymentStatusControllerTest`.
- Integration and concurrency: `payment/flow/CardPaymentFlowTest`, `payment/flow/PspSecurityFlowTest`, `payment/flow/PaymentConcurrencyFlowTest`, `payment/flow/CallbackEndToEndTest`.
- Supporting behavior: `auth/PspAuthenticationFilterTest`, `auth/PspSignatureTest`, `callback/service/CallbackDeliveryServiceTest`, `callback/service/CallbackPayloadFactoryTest`, `callback/service/CallbackBackoffTest`, `callback/transport/HttpCallbackTransportTest`, `fx/CurrencyConversionServiceTest`, `fx/ExchangeRateRefreshServiceTest`, `issuing/CardIssuingServiceTest`, `audit/AuditServiceTest`.
- Frontend utility/API tests run with `npm test` (`node --test`): `src/api/bankApi.test.js` and tests under `src/lib/` cover requests/errors, card validation/masks/brands, countdown, formatting, messages, state, redirects and route parsing.
- Frontend checks: `npm run lint` and `npm run build`.
- Known gap: there is no browser-level end-to-end or React component test; the Node tests cover API and pure utility behavior.