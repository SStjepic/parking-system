# Bank customer authentication and self-service API

- **Owner:** student 2
- **Systems:** Bank backend, Bank frontend
- **Status:** Customer authentication and account overview UI implemented
- **Spec:** Bank customer authentication, MFA and access to own banking data

## Scope

In: authentication for individual customers, required first-login password change, TOTP enrollment/verification, and read-only API access to the caller's own profile, accounts, balances and masked cards. The Bank web frontend at `/customer` provides login, MFA setup/verification and an authenticated account overview.

Out: customer profile editing, card-detail UI, React Native app, customer-initiated account opening, payments/transfers, password reset, MFA recovery and retrieval of full PAN/CVV.

## Flow

1. A bank employee provisions an individual customer and receives the temporary password once from the account-opening response.
2. The customer calls `POST /api/customer/auth/login`; the Bank returns a 10-minute `PASSWORD_CHANGE`, `MFA_SETUP` or `MFA_PENDING` token.
3. First login requires changing the temporary password using the shared Bank password policy.
4. A customer without MFA calls setup, scans or imports the returned `otpauthUri` with an authenticator app, then confirms the first TOTP code. The secret is encrypted at rest and shown only in the setup response.
5. Later logins return `MFA_PENDING`; a valid, not-yet-used TOTP step issues a 30-minute `FULL` token.
6. With a full token, the customer reads `/me`, `/accounts` and `/accounts/{accountId}/cards`. The principal UUID scopes queries; a foreign account ID is returned as `404`.
7. The web portal opens an account overview: name/email, the first RSD account sorted by account number, ledger and available balances, plus any remaining owned accounts. Refresh reloads profile/accounts; logout removes credentials from React memory.

The `/customer` page keeps phase/full tokens and the unconfirmed TOTP setup response in React memory only. Closing or refreshing the page clears them; the customer starts again by logging in. The QR image is generated locally from the returned `otpauthUri`.

## Rules and validation

- Only active `INDIVIDUAL` customers with a password hash can authenticate. Email is trimmed and lowercased; login errors do not reveal whether the account exists.
- Initial password change follows `employee/service/PasswordPolicy.java`: 12 or more characters, at most 72 UTF-8 bytes, at least one letter and digit, excludes the full email or an email local part of at least four characters, and cannot reuse the temporary password.
- TOTP follows [ADR 0008](../decisions/0008-mfa-with-authenticator-apps.md): six digits, 30-second period, ±1 step clock window, single-use time step, and no SMS/email fallback.
- For an existing individual account, five failed password or TOTP attempts lock login/MFA for 15 minutes. Counters and lock timestamps are stored per customer; values are configurable through `app.customer.max-failed-attempts` and `app.customer.lock-minutes`.
- Phase tokens cannot read customer data. `/api/customer/**` is deny-by-default; unknown customer routes remain denied.
- Profile DTOs omit JMBG and identity-document numbers. Account DTOs expose ledger and available balance separately. Card DTOs expose only last four digits, expiry and cardholder name.
- Successful authentication, MFA and customer-data responses use `Cache-Control: no-store`.

## Edge cases and special cases

The parking/payment special cases 1–8 do not apply to this authentication-only API; the relevant customer-auth failure cases are:

| Case | Handling |
| --- | --- |
| Unknown email, wrong password, disabled customer or locked account | Generic `401`; no customer data or phase token. |
| Reused TOTP step or invalid code | Reject and count as a failed MFA attempt; atomic update prevents concurrent replay. |
| Employee token used on customer routes or customer token used on employee routes | Rejected; tokens use separate signing keys, issuer, principal and filter. |
| Pending MFA/password-change token requests profile or account data | `403`; only `FULL` phase is authorized. |
| Known account ID belonging to a different customer | Owner-scoped account query returns `404`; no card data is read. |
| Customer account becomes inactive | Filter rejects existing tokens on subsequent requests. |

## Security

- `CustomerAuthenticationFilter` validates the customer token and current database active/password marker on every customer API request. It never trusts a customer ID from a body or query string.
- `CustomerTokenService` uses `CUSTOMER_JWT_SECRET`, separate from `JWT_SECRET`; `CustomerPrincipal` contains no employee role claims.
- TOTP secrets use `CUSTOMER_TOTP_SECRET`, `CRYPTO_CUSTOMER_TOTP_ENCRYPTION_KEY` and the immutable customer UUID as encryption context. PII encryption keys remain separate.
- Login/password/code DTOs and token/setup responses redact `toString()`. Audit events record customer ID and action, never password, token, TOTP code, secret or card payload.
- The Bank handles card data, so relevant authentication and access controls are tracked under PCI DSS requirements 7, 8 and 10 in [the control map](../security/pci-dss.md). Customer identity-number encryption is hardening, not a PCI claim.

## Customer account overview

`frontend/src/components/customer/CustomerDashboard.jsx` reuses existing customer profile/account endpoints after FULL authentication. It displays backend amounts without computing balances, and keeps the mobile app's first-RSD-account selection. No payment/transfer capability or persistence is added.

- Empty accounts and missing RSD account have explicit messages; other currencies remain visible.
- Refresh clears old balances while loading. Network/API failures show an error and allow refresh; a failed load cannot leave an old balance presented as current.
- Expiry, including after backgrounding the tab, or a 401/403 from a read clears the full session and returns to login with a safe message.
- Logout aborts pending requests; late responses cannot repopulate the dashboard. No token/profile/account data is written to browser storage.
- IPS payment guidance points customers to the native scanner and confirmation flow.

## Configuration

Provide distinct 32-byte Base64 values for `CUSTOMER_JWT_SECRET` (must differ from `JWT_SECRET`) and `CRYPTO_CUSTOMER_TOTP_ENCRYPTION_KEY`. The Compose service forwards both. Existing `CRYPTO_CUSTOMER_PII_ENCRYPTION_KEY` and `CRYPTO_CUSTOMER_PII_HASH_KEY` are still needed for personal-account onboarding. All crypto-purpose keys must be distinct. Do not commit any secret values. Test profile keys are non-production fixtures.

## How to try it locally

Run the end-to-end customer auth/read tests against H2 and Flyway (no running Bank database is needed):

```powershell
docker compose run --rm --no-deps bank-backend mvn -B test '-Dtest=CustomerAuthenticationFlowTest'
```

Run all Bank backend tests:

```powershell
docker compose run --rm --no-deps bank-backend mvn -B test
```

The integration test provisions test customers/accounts/cards directly, exercises first login/MFA/replay/lockout and checks that only owner-scoped masked reads succeed. It does not call another system or a real authenticator app.

Run the Bank frontend tests, lint and production build:

```powershell
npm --prefix 'bank\frontend' test
npm --prefix 'bank\frontend' run lint
npm --prefix 'bank\frontend' run build
```

For a manual browser check, start the Bank profile and open `http://localhost:5171/customer` with a synthetic customer account.

## Tests

- `customer/controller/CustomerAuthenticationFlowTest`: password-change and MFA phases, no-store responses, replay rejection, lockout, inactive accounts, customer/employee token separation, own balance/card reads and cross-customer account denial.
- `frontend/src/api/customerApi.test.js` and `frontend/src/lib/route.test.js`: customer auth request contract, no-store fetch behavior, response validation and separate `/customer` route.
- `employee/service/EmployeeMfaServiceTest` and `auth/mfa/TotpServiceTest`: shared employee MFA flow and TOTP algorithm.
- `crypto/EncryptionServiceTest` and `crypto/CryptoKeyGuardTest`: encryption-purpose isolation and distinct-key validation.
- Known gaps: no customer profile editing/card-detail screen, password reset, MFA recovery or server-side logout endpoint; MFA recovery is also not designed in ADR 0008.
The customer API client tests also cover bearer GET reads, no-store settings, empty/malformed accounts and balances, unauthorized results and cancellation. Dashboard rendering, refresh, empty/error states and session expiry are checked through the browser.
