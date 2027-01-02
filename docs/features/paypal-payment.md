# PayPal checkout

- **Owner:** student 1
- **Systems:** PSP backend and frontend
- **Status:** Done
- **Spec:** PayPal payment method

## Scope

In:

- Merchant configures PayPal with a merchant-owned client ID and client secret.
- Buyer is redirected to PayPal to approve a capture-intent order, then returned to the PSP for server-side capture.
- PSP converts the transaction amount to USD using the Bank's public conversion rates and stores the rate and USD amount.
- Merchant status and webhook amounts remain the original PSP transaction values.

Out:

- PayPal refunds.
- Crypto payment execution.

## Flow

1. The buyer selects PayPal. The PSP moves the transaction to `PENDING` and persists a PayPal payment attempt, stable provider idempotency IDs, and an encrypted credential snapshot.
2. Outside the database transaction, the PSP reads the Bank's source-currency and USD rates, calculates a two-decimal USD amount, and persists the quote and rates.
3. The PSP requests a merchant-scoped OAuth token and creates an Orders v2 `CAPTURE` order. It persists the order ID and validates the HTTPS PayPal approval link before returning it.
4. The frontend automatically redirects the buyer to the validated PayPal approval link. The buyer approves on PayPal, which redirects to the server-configured PSP frontend URL.
5. The frontend posts the returned order ID to the PSP. The PSP matches it against the stored order and captures with the same stored merchant credentials and capture idempotency ID.
6. The PSP verifies the capture status, reference, currency, and amount before confirming success through `PaymentOutcomeService`; the existing webhook outbox notifies the merchant with the original transaction amount/currency.
7. If the buyer returns through PayPal's cancel URL, the PSP records terminal `FAILED`. It does not offer another method or reopen the payment.

See the [PSP → PayPal API contract](../api/psp-paypal.md) and [ADR 0031](../decisions/0031-paypal-checkout-in-psp.md).

## Rules and validation

- Merchant client secrets are AES-GCM encrypted with `PSP_PAYMENT_METHOD_CONFIG_KEY`; the public merchant-method response only includes the client ID. Editing a configured method with a blank secret preserves the old secret.
- Each pending PayPal attempt snapshots its credentials encrypted so credential edits do not change the account used to capture that order. The snapshot is cleared after success, rejection, or cancellation.
- USD uses the Bank rate (`RSD per 1 USD`). For a non-RSD transaction, the PSP uses both source and USD rates. It rounds once to USD cents with `HALF_UP`; a value rounding to zero is rejected.
- The selection response includes the converted USD amount and currency for display or fallback. The merchant transaction and webhook retain the original amount/currency.
- The PSP trusts neither the approval redirect nor buyer-supplied order IDs. It captures and validates the PayPal response server-side.
- Provider timeouts/5xx leave the transaction pending. The same persisted PayPal request ID is reused on retry.
- Cancellation is terminal `FAILED`; refunds are not implemented. If a successful capture races with cancellation, its capture ID is recorded and a warning is logged while transaction status remains `FAILED`.

## Edge cases and special cases

| Case                                                               | Handling                                                                                          |
| ------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------- |
| Missing/stale Bank rate                                            | Leave pending and return a retryable provider-unavailable response.                               |
| Unsupported source currency or amount below USD minor-unit minimum | Settle `ERROR`; no PayPal order is created.                                                       |
| PayPal create timeout                                              | Keep pending and retry with the same create idempotency ID.                                       |
| Browser return with an unknown PayPal order ID                     | Reject without capture or status change.                                                          |
| Capture timeout/5xx                                                | Keep pending and allow retry with the same capture idempotency ID.                                |
| Capture response is not completed                                  | Keep pending; do not report success.                                                              |
| Capture response amount/currency/reference mismatch                | Settle `ERROR`; do not report success.                                                            |
| Buyer cancellation                                                 | Settle terminal `FAILED`; do not capture.                                                         |
| Capture races with cancellation                                    | Keep cancellation final, record the capture reference, and log a warning; no refund is available. |

## Security

- PayPal credentials are server-side only, encrypted at rest, and excluded from responses and logs.
- The merchant chooses their own PayPal account by configuring its REST app credentials.
- PayPal API calls require HTTPS, have bounded timeouts, and do not follow redirects. Approval links are restricted to official PayPal HTTPS hosts.
- Return and cancel URLs are built from `PSP_FRONTEND_BASE_URL` and the payment token; request URLs cannot redirect the buyer elsewhere.
- Final success requires a verified provider capture. The public buyer endpoints require the unguessable payment token and match the PayPal order ID to stored state.
- This flow does not receive card data and does not claim a new PCI DSS control.

## Configuration

- `PSP_PAYMENT_METHOD_CONFIG_KEY`: separate, stable Base64-encoded 32-byte key. Generate with `openssl rand -base64 32`; keep it stable and secret.
- `PSP_PAYPAL_API_BASE_URL`: defaults to `https://api-m.sandbox.paypal.com`; set to `https://api-m.paypal.com` for live credentials.
- `PSP_FRONTEND_BASE_URL`: publicly reachable PSP frontend origin used for PayPal return/cancel URLs. It defaults to `http://localhost:5173` for local development.
- The Bank's public conversion API must have fresh rates for the original currency and USD.
- Configure a PayPal REST app in the corresponding sandbox/live environment and enter its client ID and secret in the PSP merchant settings.

## How to try it locally

1. Set `PSP_PAYMENT_METHOD_CONFIG_KEY` in `.env`; keep it separate from `PSP_OUTBOX_KEY`.
2. Start the Bank and PSP profiles with current Bank conversion rates and PayPal sandbox access:

   ```sh
   docker compose --profile bank --profile payment-processor up --build --wait
   ```

3. Configure a PayPal sandbox REST app's client ID and secret in the merchant dashboard and activate PayPal.
4. Create a test transaction, select PayPal, verify the browser redirects to PayPal, approve or cancel there, and verify the final PSP status.

## Tests

- `PayPalPaymentPluginTests` and `PaymentMethodSecretCipherTests`: validation and encrypted secret storage.
- `PaymentMethodServiceTests`: blank-secret edit behavior and response redaction.
- `PayPalClientTests`: OAuth, order creation, capture validation, and idempotency headers using a mock HTTP server.
- `PayPalCurrencyConverterTests`: Bank-rate conversion and USD rounding.
- `PayPalPaymentInitializerTests`: verified capture and terminal cancellation behavior.
- `PublicPayPalControllerTests`: buyer return/cancel endpoints.
