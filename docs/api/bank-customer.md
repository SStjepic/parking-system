# Customer → Bank: Authentication and self-service API

- **Provider:** Bank
- **Consumer(s):** Bank customer client; authentication and the account overview are available in the Bank web frontend at `/customer`.
- **Status:** Implemented
- **Owners:** student 2

## Authentication

`POST /api/customer/auth/login` starts a multi-phase login using the customer's normalized email and password. Successful password authentication returns a short-lived customer-only JWT with one phase: `PASSWORD_CHANGE`, `MFA_SETUP` or `MFA_PENDING`. Only after the required password change and TOTP confirmation does the Bank issue a `FULL` customer JWT.

Send the token as `Authorization: Bearer <token>`. Customer JWTs use a dedicated signing key and issuer; employee tokens are not accepted. Phase tokens authorize only the next authentication operation. A full session lasts 30 minutes and phase tokens last 10 minutes. For an existing individual customer, five failed password or TOTP attempts lock login/MFA for 15 minutes. Successful authentication and customer-data responses use `Cache-Control: no-store`.

## Endpoints

### `POST /api/customer/auth/login`

Authenticate an individual customer. Idempotent: no; each successful password check issues a new phase token.

Request:

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `email` | string | yes | Customer email; lookup normalizes it by trimming and lowercasing. |
| `password` | string | yes | Current password, including the one-time temporary password on first login. |

Response `200`:

| Field | Type | Description |
| --- | --- | --- |
| `token` | string | Customer-only bearer JWT. |
| `phase` | string | `PASSWORD_CHANGE`, `MFA_SETUP` or `MFA_PENDING`. |
| `expiresAt` | string | Token expiry as an ISO-8601 timestamp. |

### `POST /api/customer/auth/password`

Change the initial temporary password. Requires a `PASSWORD_CHANGE` token. Idempotent: no.

Request fields: `currentPassword` and `newPassword` (strings, both required). The new password follows the Bank policy: at least 12 characters, at most 72 UTF-8 bytes, includes a letter and digit, and must not contain the email address or an email local part of at least four characters, or reuse the current password.

Response `200`: the same token response shape; phase advances to `MFA_SETUP` or `MFA_PENDING`.

### `POST /api/customer/auth/mfa/setup`

Start TOTP enrollment with a `MFA_SETUP` token. Idempotent: no; a new request replaces an unconfirmed enrollment secret.

Response `200`: `{ "secret": "...", "otpauthUri": "otpauth://totp/..." }`. The client may render the URI as a QR code. This response is `no-store`; the secret is not returned after enrollment.

### `POST /api/customer/auth/mfa/confirm` and `POST /api/customer/auth/mfa/verify`

Confirm enrollment with a `MFA_SETUP` token or complete a later login with an `MFA_PENDING` token. Request: `{ "code": "123456" }`. TOTP uses six digits and a 30-second period; accepted steps are one-use. A successful response returns a `FULL` customer token with `no-store`. Errors: `400` malformed code or enrollment not started, `401` invalid/replayed code, expired token or locked customer, `403` wrong phase.

### `GET /api/customer/me`

Return the authenticated customer's basic profile. Requires `FULL` token; no request IDs are accepted. Response includes name, email, date of birth, nationality, address and phone number; it excludes JMBG and identity-document numbers. Idempotent: yes.

### `GET /api/customer/accounts`

List accounts belonging to the principal's customer UUID. Each item includes account ID, account number, currency, ledger `balance` and `availableBalance` (`balance - reservedBalance`). Idempotent: yes.

### `GET /api/customer/accounts/{accountId}/cards`

List masked card details for an account owned by the principal. Each item includes card ID, `last4`, expiry month/year and cardholder name; PAN, CVV, ciphertext and hashes are never returned. A missing or another customer's account returns `404`. Idempotent: yes.

## Errors

| Status | When |
| --- | --- |
| `400` | Invalid request fields, incorrect current password, password policy rejection, or MFA enrollment not started. |
| `401` | Invalid credentials, invalid/expired token, inactive or locked customer, or invalid/replayed TOTP code. |
| `403` | A valid phase token is used for an operation not allowed in that phase. |
| `404` | The requested account does not exist or is not owned by the authenticated customer. |
| `409` | MFA is already enabled for the customer. |

## Statuses and state transitions

`PASSWORD_CHANGE` → `MFA_SETUP` → `FULL` on initial enrollment. Later login: `MFA_PENDING` → `FULL`. Only a `FULL` customer token may read profile, accounts or cards. Disabled customers and expired tokens cannot access customer data.

## Timeouts, retries, failure handling

There are no outbound calls. A failed password or TOTP attempt returns the same generic `401` credential response; clients must not infer whether an email exists. The client must restart login after a phase token expires. No password-reset, MFA-recovery, refresh-token or logout endpoint exists.

## Example

```http
POST /api/customer/auth/login
Content-Type: application/json

{"email":"mila@example.com","password":"<temporary-password>"}
```

```json
{"token":"<redacted>","phase":"PASSWORD_CHANGE","expiresAt":"2026-12-08T21:30:00Z"}
```