# PSP Bank payment integration

- **Owner:** student 1, with student 2 for the Bank contract
- **Systems:** PSP backend, Bank backend
- **Status:** Bank callbacks and PSP receiver implemented; PSP-to-merchant notification pending
- **Spec:** Card payment, PSP-to-Bank payment API and Bank-to-PSP status callback

## Scope

In:

- Signed PSP → Bank payment initialization.
- PSP payment page with Card/QR method selection.
- Bank callback verification and PSP payment-status mapping.
- PSP status polling model and Bank reversal support on the Bank side.
- Final Bank callback replay protection.

Out:

- PayPal and crypto plugin services.
- PSP outbox delivery of final statuses to merchants.
- Status query endpoints for merchants.
- Refund API and refund webhooks.

## Flow

1. A Parking or other merchant initializes a PSP transaction.
2. The buyer selects a PSP payment method.
3. For a Bank method, the PSP sends a signed `POST /api/bank/payments` request.
4. The Bank creates a payment form and returns `paymentId`, `paymentUrl` and
   an RSD amount/conversion when required.
5. The buyer completes the Bank form.
6. The Bank moves the transaction to `RESERVED`, `FAILED`, or `EXPIRED`.
7. The Bank sends a signed callback to
   `http://payment-processor-backend:8083/api/bank/callback`.
8. The PSP verifies the callback, deduplicates `eventId`, compares the stored
   amount/currency/STAN data, and updates the PSP transaction.
9. The PSP should create a final-status notification for the merchant and
   deliver it to the configured webhook URL.

## Rules and validation

- PSP → Bank headers are `X-Merchant-Id`, `X-Timestamp`, and `X-Signature`.
- The signature is timestamped HMAC-SHA256 over the exact request target and
  body bytes.
- Bank callbacks use the same timestamped HMAC mechanism and `X-Event-Id`.
- A callback timestamp must be within the configured tolerance.
- `merchantId` and the callback merchant ID must match PSP configuration.
- PSP callback processing requires a matching stored transaction and amount.
- Bank states map to PSP states:

  | Bank state | PSP state |
  | --- | --- |
  | `RESERVED` | `SUCCESS` |
  | `FAILED` | `FAILED` |
  | `EXPIRED` | `EXPIRED` |
  | `CREATED` / `REVERSED` | ignored until reversal/refund handling exists |

- The PSP's shared `PaymentOutcomeService` applies final payment outcomes, records status history, and queues the merchant webhook in the same transaction. Bank-specific callback validation and status mapping remain in the Bank integration.
- PSP and Bank initialization remain idempotent on their documented keys.
- Browser payment success is never used as the sole transaction confirmation.

## Security

- HMAC authenticates both request and callback messages but does not replace TLS
  in deployment.
- `PSP_BANK_MERCHANT_ID` identifies the PSP's Bank integration; it is separate
  from the merchant seller tax ID.
- `PSP_BANK_HMAC_KEY` must be the Base64-encoded 32-byte key issued by the
  Bank for the configured merchant. The PSP decodes it and uses the resulting
  raw key bytes for Bank requests and callbacks.
- PSP → Parking webhook secrets use a separate format and remain UTF-8 strings;
  they are not decoded as Base64.
- `PSP_BANK_BASE_URL` is server-to-server only.
- Card PAN, expiry and CVV go only to the Bank and must never reach Parking or logs.

## Configuration

| Variable | Purpose |
| --- | --- |
| `PSP_BANK_BASE_URL` | Bank backend URL |
| `PSP_BANK_MERCHANT_ID` | Bank-issued PSP merchant ID |
| `PSP_BANK_HMAC_KEY` | PSP signing key for PSP → Bank and Bank → PSP |
| `PSP_BANK_ALLOWED_REDIRECT_ORIGIN` | Accepted browser origin for Bank return URLs |

Local Docker defaults:

```dotenv
PSP_BANK_BASE_URL=http://bank-backend:8081
PSP_BANK_MERCHANT_ID=MRC-DEV-PSP
PSP_BANK_HMAC_KEY=<base64-key-issued-by-bank>
PSP_BANK_ALLOWED_REDIRECT_ORIGIN=http://localhost:5171
```

Use the Base64-encoded key returned by Bank onboarding without changing it.
The PSP decodes it to the exact 32 key bytes used by the Bank. Do not commit
deployment secrets.

## How to try it locally

1. Start all profiles:

   ```powershell
   docker compose --profile all up --build --wait
   ```

2. Configure PSP integration URLs and create an API key.
3. Start a Parking checkout and open the returned PSP payment URL.
4. Select Card and verify the browser redirects to the Bank form.
5. Issue a fictional card through the Bank employee portal.
6. Submit it to the Bank form.
7. Inspect the PSP Bank callback event and transaction status.

## Tests

- PSP: `BankPaymentClientTests`, `BankCallbackServiceTests`,
  `BankCallbackProcessorTests`, `PspSignatureTests`.
- Bank: `PspAuthenticationFilterTest`, `PspSignatureTest`,
  `PaymentControllerTest`, `CallbackDeliveryServiceTest`.
- Known gap: no PSP-to-merchant notification outbox is implemented yet.
