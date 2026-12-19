# Backend

The backend is a Spring Boot service backed by PostgreSQL. It exposes merchant-only integration and payment-method settings APIs used by the dashboard and other payment flows.

## Local Development

The application targets Java 21 and listens on port `8083`. Flyway applies database migrations at startup. The default local database configuration is PostgreSQL at `localhost:5433`, database `payment_processor`; override it with `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` as needed.

From this directory, run the tests and start the service with the Maven wrapper:

```powershell
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

## Merchant Integration Settings

All routes below require an authenticated merchant session and use the `/api/merchant/integration` base path.

| Method and path | Description | Request body |
| --- | --- | --- |
| `GET /api/merchant/integration` | Read the merchant's PSP URL, configured credential hints and integration URLs. If no settings row exists yet, returns an empty view. | None |
| `PUT /api/merchant/integration/urls` | Validate and save the four merchant return/webhook URLs. | `successUrl`, `failedUrl`, `errorUrl`, `webhookUrl` |
| `POST /api/merchant/integration/api-key/regenerate` | Create or rotate the merchant API key. | None |
| `POST /api/merchant/integration/webhook-secret/regenerate` | Create or rotate the webhook signing secret. | None |

The settings view has the following shape:

```json
{
  "merchantId": "<merchant UUID>",
  "pspBaseUrl": "http://localhost:8083",
  "apiKey": {
    "generated": false,
    "hint": null,
    "createdAt": null,
    "lastUsedAt": null
  },
  "webhookSecret": {
    "generated": false,
    "hint": null,
    "createdAt": null,
    "lastUsedAt": null
  },
  "urls": {
    "successUrl": null,
    "failedUrl": null,
    "errorUrl": null,
    "webhookUrl": null
  }
}
```

Update all URL fields together:

```json
{
  "successUrl": "https://merchant.example.com/payment/success",
  "failedUrl": "https://merchant.example.com/payment/failed",
  "errorUrl": "https://merchant.example.com/payment/error",
  "webhookUrl": "https://merchant.example.com/payment/webhook"
}
```

Each URL is required, trimmed, and limited to 2,048 characters. A URL must have a host and must not contain username/password information or a fragment. HTTPS is required when `psp.integration.allow-insecure-urls=false`; the current `application.properties` sets this property to `true`, which permits HTTP. Set it to `false` in production.

Credential regeneration returns the full secret and its creation time once:

```json
{
  "apiKey": "psp_sk_<generated token>",
  "createdAt": "<ISO-8601 timestamp>"
}
```

The webhook response uses `webhookSecret` instead of `apiKey`. Both responses set `Cache-Control: no-store`; capture the value securely because subsequent `GET` requests return only whether it was generated, a masked hint, and timestamps. API keys are stored as SHA-256 hashes, while webhook secrets are encrypted with the configured `PSP_OUTBOX_KEY` (a Base64-encoded 32-byte key).

Invalid URL requests return a field-error map in the problem response's `errors` property.

## Merchant Payment Methods

All routes require an authenticated merchant session and use the `/api/merchant/payment-methods` base path. The current catalog contains `CARD` and `QR`.

| Method and path | Description | Request body |
| --- | --- | --- |
| `GET /api/merchant/payment-methods` | List the catalog with this merchant's state, configuration and dynamic form metadata. | None |
| `PUT /api/merchant/payment-methods/{code}/config` | Validate and save a method's configuration; optionally activate it. | `{"config": {"<field>": "<value>"}, "activate": true}` |
| `PUT /api/merchant/payment-methods/{code}/status` | Activate or deactivate a previously configured method. | `{"active": true}` |

Each list item contains `code`, `name`, `state` (`NOT_CONFIGURED`, `INACTIVE`, or `ACTIVE`), `enabledGlobally`, `config`, `fields`, and `canDeactivate`. The `fields` items describe the form (`name`, `label`, `type`, `required`, `maxLength`), so clients can render method-specific fields dynamically.

| Code | Required configuration fields | Validation |
| --- | --- | --- |
| `CARD` | `accountNumber` | Up to 22 characters; account format is `NNN-N...-NN`, with 3 bank digits, 1–13 middle digits, and 2 check digits. Whitespace is removed and the middle part is zero-padded to 13 digits when saved. |
| `QR` | `accountNumber`, `receiverName` | Same account validation; receiver name is limited to 70 characters. |

Example configuration request:

```json
{
  "config": {
    "accountNumber": "160-0000000012345-12",
    "receiverName": "Example Merchant"
  },
  "activate": true
}
```

The `receiverName` field is only applicable to QR. The server validates configuration against the selected method's plugin metadata and returns validation errors per field. A method must be globally enabled before it can be activated. Deactivation is rejected if it would leave the merchant with no active payment methods. The active methods are also the methods considered available to payment flows for that merchant.

Payment-method errors use a problem response with a string `code`; validation failures include an `errors` object keyed by field name. Other common error responses use the `ErrorResponse` shape (`code`, `message`, `errors`).

## Payment-Method Audit Events

Configuration and state changes are written to the audit table rather than logged with payment configuration values. The recorded actions are `PAYMENT_METHOD_CONFIGURED`, `PAYMENT_METHOD_ACTIVATED`, and `PAYMENT_METHOD_DEACTIVATED`; events include the actor, request IP, and payment-method resource ID. Flyway migration `V10__audit_payment_method_changes.sql` extends the audit-action constraint for these events. Migration `V9__payment_methods.sql` creates and seeds the CARD/QR catalog and merchant configuration table.