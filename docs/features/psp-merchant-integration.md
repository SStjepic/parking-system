# PSP merchant integration configuration

- **Owner:** student 1
- **Systems:** PSP backend and PSP merchant frontend
- **Status:** Implemented for local configuration; PSP-to-Parking webhook delivery pending
- **Spec:** PSP client/admin portal, merchant subscription and integration settings

## Scope

In:

- Merchant login and integration settings.
- Merchant-specific API key creation and webhook signing-secret generation.
- Success, failed, error and webhook URLs.
- PSP public base URL and merchant ID shown in the integration UI.

Out:

- Merchant profile and transaction-history APIs.
- Merchant webhook delivery.
- Production key rotation workflows for Bank-side PSP credentials.

## Flow

1. A logged-in `MERCHANT` opens **Integration**.
2. The frontend loads `GET /api/merchant/integration`.
3. The backend resolves the integration row owned by the authenticated merchant.
4. The merchant can save server-validated redirect and webhook URLs.
5. The merchant can generate or regenerate an API key and webhook signing secret.
6. Generated secret values are returned once. Later responses contain only status and masked hints.

## Rules and validation

- Integration URLs must be absolute HTTP(S) URLs.
- URLs must have a host and cannot contain embedded credentials or fragments.
- The success, failed and error URLs are browser-facing and must use published
  `localhost` ports during local development.
- The webhook URL is server-facing and may use Docker service names.
- API keys and webhook secrets are generated once and not returned in full
  after leaving the integration page.
- API keys are stored as lowercase SHA-256 hashes. Full webhook secrets are
  encrypted at rest with `PSP_OUTBOX_KEY`.
- The integration configuration belongs to a merchant row. One merchant cannot
  read or change another merchant's configuration.

## Security

- Merchant integration routes require an authenticated `MERCHANT` session and CSRF.
- API keys identify Parking calls to PSP `/api/merchant/transactions`.
- Webhook secrets authenticate PSP status notifications to the merchant.
- Never place the API key or webhook secret in a URL, browser log, audit event or
  application log.
- Redirects do not prove a payment. The PSP must deliver a signed webhook and the
  merchant must apply server-side state from that event.

## Configuration

| Variable | Used by | Purpose |
| --- | --- | --- |
| `PSP_OUTBOX_KEY` | PSP backend | Encrypts temporary merchant passwords and webhook secrets |
| `PSP_API_KEY` | Parking backend | Authentication for Parking → PSP transaction calls |
| `PSP_WEBHOOK_SECRET` | Parking backend | Verifies PSP → Parking webhook signatures |
| `PSP_BASE_URL` | Parking backend | Server-to-server PSP base URL |

Local Docker values use:

- PSP frontend: `http://localhost:5173`
- PSP backend: `http://payment-processor-backend:8083`
- Parking frontend: `http://localhost:5172`
- Parking webhook: `http://parking-backend:8082/api/payments/webhook`
- Parking success: `http://localhost:5172/payment/success`
- Parking failed: `http://localhost:5172/payment/failed`
- Parking error: `http://localhost:5172/payment/error`

Keep secrets in the repository-root `.env`, not in `docker-compose.yaml`. Restart
containers after changing environment variables.

## How to try it locally

```powershell
docker compose --profile payment-processor up --build --wait
```

Open `http://localhost:5173`, log in as a merchant, and open **Integration**.
Save the four Parking integration URLs and generate:

- one API key for Parking,
- one webhook signing secret for PSP → Parking notifications.

The API key is entered as `PSP_API_KEY` in Parking's environment. The full PSP
webhook secret is entered as `PSP_WEBHOOK_SECRET` in Parking's environment.

## Tests

- `integration/MerchantIntegrationControllerTests`
- `integration/MerchantIntegrationServiceTests`
- `integration/IntegrationUrlValidatorTests`
- `integration/CredentialGeneratorTests`
- Frontend checks: PSP `npm run lint` and `npm run build`
