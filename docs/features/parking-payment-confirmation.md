# Parking payment confirmation and return

- **Owner:** student 3
- **Systems:** Parking backend and frontend; PSP webhook provider
- **Status:** Implemented on Parking; depends on PSP webhook delivery
- **Spec:** parking session activation, payment webhook, special cases and return pages

## Scope

In:

- Signed PSP webhook reception.
- Idempotent, amount/currency/transaction validation.
- Parking order and session state changes.
- Success, failure and error browser return pages.
- Polling the stored Parking order after browser return.

Out:

- Browser redirect state being authoritative.
- PSP status polling from Parking.
- Refund execution.
- Parking session extension payment.

## Flow

1. Parking creates an order and a `PENDING_PAYMENT` session.
2. The browser receives the PSP success/failed/error return URL.
3. The parking frontend appends no status from the URL to application data.
4. It loads `GET /api/orders/{merchantOrderId}` for the logged-in owner.
5. In parallel, the PSP sends `POST /api/payments/webhook`.
6. Parking verifies the HMAC signature and timestamp.
7. Parking stores the event once and applies it transactionally.
8. `SUCCESS` activates or refunds the session according to the state rules.
   `FAILED`, `ERROR`, and `EXPIRED` cancel the open order/session.

## Return URL contract

The browser URL must use a Parking-published route:

```text
http://localhost:5172/payment/success?merchantOrderId=<UUID>
http://localhost:5172/payment/failed?merchantOrderId=<UUID>
http://localhost:5172/payment/error?merchantOrderId=<UUID>
```

The PSP may choose the outcome route, but Parking ignores the route name as a
status. It displays the state read from its own database.

The return page is informational and may arrive before the webhook. It polls
the order for 60 seconds while it remains `CREATED` or `PENDING_PAYMENT`.

## Rules and validation

- The redirect query parameter must contain an UUID.
- The order must belong to the logged-in user.
- Unknown, malformed or another user's order does not expose another state.
- Parking verifies `eventId`, amount, currency and stored PSP transaction ID.
- A webhook event is stored once by `eventId`.
- Parking changes state in short database transactions without outbound calls.
- A successful webhook activates the session unless it overlaps another paid
  time or the paid time has already ended.
- Browser display status never changes the order or session.

## Security

- Webhook signatures use timestamped HMAC-SHA256 with the
  `PSP_WEBHOOK_SECRET`.
- The webhook URL is unauthenticated for sessions but authenticated by HMAC.
- Every success/failure result is audited through Parking status history.
- The full webhook secret and signature must not be logged.
- A redirect can be forged or delayed; only Parking's verified webhook delivery
  can change payment state.

## Configuration

Local Parking environment:

| Variable | Purpose |
| --- | --- |
| `PSP_BASE_URL` | PSP backend URL |
| `PSP_API_KEY` | Parking's bearer key for Parking → PSP |
| `PSP_WEBHOOK_SECRET` | HMAC secret used for PSP → Parking webhooks |

Local PSP integration values:

| Integration field | Local value |
| --- | --- |
| `successUrl` | `http://localhost:5172/payment/success` |
| `failedUrl` | `http://localhost:5172/payment/failed` |
| `errorUrl` | `http://localhost:5172/payment/error` |
| `webhookUrl` | `http://parking-backend:8082/api/payments/webhook` |

## How to try it locally

1. Start Parking and log in.
2. Create a vehicle and open **Park**.
3. Start checkout. The return order must show `PENDING_PAYMENT`.
4. Configure the PSP integration URLs above.
5. For manual verification, send a signed PSP webhook body to Parking.
6. Open or reload the matching return page.
7. Inspect the order and session tables.

```powershell
docker compose exec parking-db psql -U postgres -d parking_system -c `
  "select merchant_order_id, psp_transaction_id, status, paid_at from parking_orders order by updated_at desc;"
docker compose exec parking-db psql -U postgres -d parking_system -c `
  "select event_id, status, received_at from webhook_events order by received_at desc;"
```

## Tests

- `session/service/PaymentLifecycleClampTests`
- `payment/service/WebhookSignatureVerifierTests`
- `payment/controller/WebhookControllerTests`
- `payment/controller/PaymentConcurrencyTests`
- `session/controller/OrderControllerTests`
- Frontend: `PaymentResultPage` polling and unknown-order behavior
