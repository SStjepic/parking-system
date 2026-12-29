# Local Docker and integration configuration

- **Owner:** team
- **Systems:** Docker Compose, Bank, Parking and Payment Service Provider
- **Status:** Implemented for local development
- **Spec:** three independent systems, local ports and cross-system communication

## Scope

This document describes the environment variables needed to start the three
systems locally and to establish the three HTTP boundaries:

1. Parking → PSP
2. PSP → Bank
3. PSP → Parking

It does not document production secrets or replace a secret manager.

## Configuration file rules

- Put local overrides in the repository-root `.env`.
- `.env` is gitignored and must not contain real deployment secrets.
- `.env.example` documents variable names without reusable real credentials.
- `docker-compose.yaml` uses safe local defaults only where the project already
  does so.
- Restart the affected Compose services after changing `.env`.

List effective values with:

```powershell
docker compose exec parking-backend printenv PSP_API_KEY PSP_BASE_URL
docker compose exec payment-processor-backend printenv PSP_BANK_MERCHANT_ID PSP_BANK_BASE_URL
```

Do not print full secrets in chat or application logs.

## Parking → PSP

Parking sends authenticated requests to:

```text
http://payment-processor-backend:8083
```

Configure these variables:

| Variable | Example local value | Who uses it |
| --- | --- | --- |
| `PSP_API_KEY` | `psp_sk_<generated>` | Parking sends this bearer key |
| `PSP_BASE_URL` | `http://payment-processor-backend:8083` | Parking calls the PSP backend |
| `PSP_WEBHOOK_SECRET` | `psp_whsec_<generated>` | Parking verifies PSP signatures |

The PSP stores only the SHA-256 hash of `PSP_API_KEY`. A leading or trailing
character, including a typo such as `-psp_sk_...`, makes the key fail
authentication.

## PSP → Bank

The PSP calls the Bank over the public Docker network:

```text
http://bank-backend:8081
```

Configure:

| Variable | Example local value | Who uses it |
| --- | --- | --- |
| `PSP_BANK_BASE_URL` | `http://bank-backend:8081` | PSP outbound HTTP client |
| `PSP_BANK_MERCHANT_ID` | `MRC-DEV-PSP` | X-Merchant-Id |
| `PSP_BANK_HMAC_KEY` | Base64-encoded 32-byte Bank-issued key | PSP and Bank signature verification |
| `PSP_BANK_ALLOWED_REDIRECT_ORIGIN` | `http://localhost:5171` | Bank form redirect origin |

The Bank stores an encrypted, Base64-encoded HMAC key. Configure that exact
Base64 value in the PSP; it decodes the key to raw bytes for Bank requests and
callbacks. The merchant ID and key must belong to the same Bank merchant record.

## PSP → Parking

Configure the PSP merchant integration with browser and server URLs:

| Field | Local value |
| --- | --- |
| `successUrl` | `http://localhost:5172/payment/success` |
| `failedUrl` | `http://localhost:5172/payment/failed` |
| `errorUrl` | `http://localhost:5172/payment/error` |
| `webhookUrl` | `http://parking-backend:8082/api/payments/webhook` |

`PSP_WEBHOOK_SECRET` in Parking must match the full webhook signing secret
generated and stored by the PSP.

### Email delivery

Parking reminders have independent `PARKING_SMTP_*` and `PARKING_EMAIL_FROM`
settings. Their defaults match the PSP transport: Gmail host/port, SMTP
authentication, required STARTTLS, and 5-second connection/read/write timeouts.
Set `PARKING_SMTP_USERNAME` and `PARKING_SMTP_PASSWORD` in `.env`; the reminder
outbox keeps its own retry and stale-session handling.

### Delaying a webhook in a local test

The optional `parking-webhook-test-proxy` Compose service is available with the
`payment-processor` or `all` profile. It is connected only to `public-api`,
does not publish a host port, and forwards only the signed webhook endpoint to
Parking. For a late-webhook test, start the full stack and set the PSP merchant
integration's `webhookUrl` to:

```text
http://parking-webhook-test-proxy:8080/api/payments/webhook
```

Keep `parking-backend` running so its expiry job can expire the session. After
the payment succeeds, stop the proxy to make PSP webhook deliveries fail:

```powershell
docker compose stop parking-webhook-test-proxy
```

When Parking has recorded the session as expired, restart the proxy. The PSP
webhook outbox retries the failed delivery and the proxy forwards it to Parking:

```powershell
docker compose start parking-webhook-test-proxy
```

After the test, restore the merchant integration's normal direct URL,
`http://parking-backend:8082/api/payments/webhook`. This proxy is for local
fault-injection tests only.

## Common mistakes

| Symptom | Check |
| --- | --- |
| PSP returns `401` to Parking | Compare `PSP_API_KEY` exactly with the key generated for the merchant |
| Bank returns `401` to PSP | Compare merchant ID and decoded 32-byte HMAC key |
| Parking result stays `PENDING_PAYMENT` | Verify the PSP has delivered a signed webhook and configured `webhookUrl` |
| Browser goes to Parking home | Use `/payment/success`, `/payment/failed`, or `/payment/error`, not `/success` |
| Payment container starts without credentials | Set the required `.env` values, then recreate the container |

## Start commands

```powershell
docker compose --profile parking up --build --wait
docker compose --profile payment-processor up --build --wait
docker compose --profile bank up --build --wait
docker compose --profile all up --build --wait
```

See [AGENTS.md](../../AGENTS.md) for the complete stack, database and test commands.
