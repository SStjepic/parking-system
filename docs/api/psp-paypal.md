# PSP → PayPal Orders v2 API

- **Provider:** PayPal
- **Consumer(s):** PSP
- **Status:** Implemented
- **Owners:** student 1

## Authentication

The PSP uses the merchant's PayPal REST app client ID and client secret to request an OAuth 2.0 client-credentials token over HTTPS. It uses the bearer token for Orders v2 calls. The credentials and access tokens are never sent to the browser or logged.

The merchant client secret is encrypted at rest with `PSP_PAYMENT_METHOD_CONFIG_KEY`. A per-payment encrypted snapshot keeps capture bound to the same merchant account if the merchant later edits their settings.

## Endpoints

### `POST /v1/oauth2/token`

Request an access token.

Request: `application/x-www-form-urlencoded`, `grant_type=client_credentials`, with HTTP Basic authentication using the merchant's client ID and secret.

The PSP requires a non-empty `access_token`. Provider error bodies are not returned to the buyer or logged.

### `POST /v2/checkout/orders`

Create a capture-intent order, idempotently using a persisted `PayPal-Request-Id`.

Request:

```json
{
  "intent": "CAPTURE",
  "purchase_units": [
    {
      "reference_id": "<PSP transaction UUID>",
      "amount": {
        "currency_code": "USD",
        "value": "12.34"
      }
    }
  ],
  "payment_source": {
    "paypal": {
      "experience_context": {
        "return_url": "https://psp.example/pay/<payment-token>/return",
        "cancel_url": "https://psp.example/pay/<payment-token>/return?paypal=cancel",
        "user_action": "PAY_NOW"
      }
    }
  }
}
```

The PSP follows only an HTTPS PayPal `approve` or `payer-action` HATEOAS link returned by PayPal. It accepts an order ID and stores the approval URL before returning the buyer redirect.

### `POST /v2/checkout/orders/{order_id}/capture`

Capture after the buyer returns from PayPal. The PSP sends an empty JSON object, `Prefer: return=representation`, and a persisted capture `PayPal-Request-Id`.

The PSP reports success only when the response order ID, `COMPLETED` order/capture states, transaction `reference_id`, USD currency, and captured amount match the stored order. A mismatch is settled as an error, never success.

## Amount conversion

The PSP uses the Bank's public `POST /api/public/exchange/convert` response rate (RSD per unit of currency) to calculate the USD order amount:

`USD = original amount × source RSD rate ÷ USD RSD rate`, rounded to USD minor units with `HALF_UP`.

The rate is indicative, not a binding FX quote. The PSP stores the source and target rates and actual PayPal USD amount with the PayPal payment. Merchant statuses and webhooks continue to report the original PSP transaction amount/currency.

## Buyer return API

PayPal returns the browser to the server-configured PSP frontend URL. The PayPal order ID arrives as the PayPal `token` query parameter; the browser posts it as `orderId` to one of these token-protected PSP routes:

- `POST /api/pay/{paymentToken}/paypal/return` — captures and verifies the stored order.
- `POST /api/pay/{paymentToken}/paypal/cancel` — records terminal `FAILED` cancellation.

The PSP requires `orderId` to match its stored PayPal order ID. A redirect or query parameter alone is not proof of success.

## Statuses and state transitions

- Order creation: PSP transaction `CREATED → PENDING`.
- Verified capture: `PENDING → SUCCESS`; merchant notification uses the original transaction amount/currency.
- Buyer cancellation: `PENDING → FAILED`, terminal for the PayPal attempt.
- Definitive provider rejection or invalid response: `PENDING → ERROR`.
- Timeout, HTTP 5xx, or unconfirmed capture: remain `PENDING`; create/capture retries reuse persisted idempotency IDs.

PayPal refunds are not supported by this integration.

## Timeouts, retries, failure handling

PayPal API requests use a 2-second connect timeout, a 5-second read timeout, and do not follow redirects. Unknown create/capture outcomes remain pending and are retried with their stored idempotency IDs. Access tokens are requested again for retries and are not persisted.

An unknown order-creation result is retried using the same idempotency ID. PayPal's idempotency protection is subject to provider retention; an automatic retry after that window could create a duplicate order. The PSP has no automatic reconciliation or age-based retry limit for an unresolved create request, so long-lived ambiguous attempts need operational review.

## References

- [PayPal Orders v2 OpenAPI specification](https://github.com/paypal/paypal-rest-api-specifications/blob/main/openapi/checkout_orders_v2.json)
- [PayPal REST API authentication](https://developer.paypal.com/api/rest/authentication/)
- [Bank public currency conversion contract](bank-public-currency-conversion.md)
