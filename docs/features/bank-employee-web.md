# Bank employee web portal

- **Owner:** student 2
- **Systems:** Bank frontend and Bank backend APIs
- **Status:** Existing portal done; deposit extension awaiting review
- **Spec:** Bank employee authentication, MFA and operational administration; PCI DSS requirements 7, 8 and 10 where scoped by [ADR 0014](../decisions/0014-pci-dss-scope-per-system.md)

## Scope

In:

- Employee password login, mandatory TOTP enrollment/verification and initial temporary-password change.
- Employee operations for personal/business account onboarding and card issuance.
- Admin employee lifecycle and PSP credential registration/key rotation screens.
- Searchable, paginated customer directory with associated account numbers and ledger/available balances for full-token employees and administrators.
- Employee-entered positive account deposits from the directory, with a required fresh TOTP step-up, idempotency and audit.
- Concise operation copy, visible keyboard focus spacing and modal confirmations for employee/account/card creation.
- One-time display of temporary passwords, PAN/CVV and PSP HMAC keys.

Out:

- Customer-facing web/mobile UI, employee role management, browser-based automated end-to-end testing, and backend operations not exposed by the existing employee APIs.

## Flow

1. Open `/employee` in the Bank web frontend. Login, password change, MFA enrollment/confirmation and MFA verification follow the token phase returned by the employee auth API.
2. The TOTP provisioning URI is rendered into a QR code locally in the browser with `qrcode`; the raw secret is shown only during setup. A full token is accepted only after the backend completes MFA.
3. The frontend fetches `GET /api/employee/me` and renders employee operations. Admin-only navigation is shown only to an `ADMIN`; backend authorization remains authoritative.
4. Employee operations submit required personal KYC details, register business customers, and issue cards through the existing API. Card issuance sends a fresh UUID `Idempotency-Key`.
5. Admin operations submit employee lifecycle changes and PSP key provisioning/rotation with a fresh TOTP value in `X-Step-Up-Code` for each mutation.
6. Employees can search the customer directory by name/email or customer type and browse account balances page by page; the API does not expose identity-document numbers, JMBG, PAN or CVV.
7. An employee selects an account in the directory, enters a positive deposit, currency-matched reason/reference and a fresh TOTP code, then confirms in the modal. The UI reuses one idempotency key for retries and refreshes the directory after success.
8. Successful employee, account, card and deposit operations use modal confirmations. Temporary passwords, card PAN/CVV and deposit responses stay in component memory and are cleared when their modal closes or the user navigates away; they are never written to browser storage.

## Rules and validation

- The frontend calls relative `/api/...` routes through the Bank Vite proxy; it does not call another system or construct backend host URLs.
- The backend validates every request and enforces employee/admin roles, token phase, one-use TOTP step-up, KYC rules and card issuance eligibility. Hiding an admin screen is not an authorization control.
- Customer-directory access requires a full employee/admin token, is paginated and audited, and returns account number plus ledger/available balance without customer identity-document numbers or card secrets.
- Deposits are credit-only: the backend validates a positive amount and matching ISO currency, then atomically writes an immutable account-deposit posting, increments ledger balance and records the actor in audit. It does not change `reservedBalance`; the available balance remains `balance - reservedBalance`.
- Every new deposit requires a fresh, one-use TOTP step-up. An identical retry by the same employee returns the original posting; the unique idempotency key prevents duplicate credits.
- The feature records an employee-entered deposit after funds have been verified by the bank's process; no cash desk, bank-transfer verification or external funding integration is included.
- Access tokens and setup secrets exist only in React component state. Reloading the page returns to login; `fetch` requests use `cache: "no-store"`, omit cookies and set `referrerPolicy: "no-referrer"`.
- Sensitive values are shown only from their one-time API response. If that response is lost, the frontend cannot retrieve the value again; use the documented backend reset/rotation flow where available.
- When the employee account response includes an account UUID, it may be carried in memory to prefill the card screen; it is discarded on logout or reload.

## Edge cases and special cases

| Case | Handling |
| --- | --- |
| Invalid credentials, expired token or rejected TOTP | Show the API error; clear submitted password/TOTP code and allow another attempt. The backend applies its lockout and replay rules. |
| MFA setup QR generation fails | Show the setup secret for manual authenticator entry and an error; no API secret is placed in browser storage. |
| Validation or duplicate account/employee error | Keep the form visible and display backend validation details; no client-side result is treated as authoritative. |
| Customer search has no matches or fails | Show an empty state or API error while keeping the search and type filters available. |
| Deposit is rejected or response is lost | Keep the modal open and the same idempotency key for retry; the backend returns the original posting for an identical retry and rejects a different payload using that key. |
| Card issue response is lost | Do not automatically retry with a new key; the backend's idempotency contract prevents replaying the PAN/CVV response. |
| One-time secret hidden or navigation occurs | Remove the response object from component state and stop rendering it. The backend has no read-back endpoint. |

## Security

- The frontend never logs request/response bodies, tokens, passwords, TOTP values, PAN/CVV or HMAC keys.
- Login and authenticated API calls use `credentials: "omit"`; cache and referrer behavior are explicitly restricted.
- QR encoding is local using the installed `qrcode` package; the `otpauth` URI is not sent to an external QR service.
- The backend `EmployeeAuthenticationFilter`, `SecurityConfig`, admin services and step-up service enforce access. Frontend role-based navigation is only presentation.
- Long internal identifiers are shortened for display with a copy-full-value action; one-time secrets remain fully readable inside their modal and are removed from component state when it closes.
- Employee auth and lifecycle controls support Bank PCI DSS requirements 7, 8 and 10 as scoped by ADR 0014. UI code does not change the control status by itself; see [pci-dss.md](../security/pci-dss.md).

## Configuration

No additional runtime secret is required by the frontend. The Bank backend must be configured with its existing employee JWT, TOTP encryption and development seed settings. The employee portal uses the same Vite `API_PROXY_TARGET` as the payment frontend.

## How to try it locally

Start the Bank profile from the repository root, then sign in at the employee route with an existing local development employee account. Use an admin account to see the employee and PSP administration panels; complete MFA with an authenticator app.

```powershell
docker compose --profile bank up --build --wait
```

Open `http://localhost:5171/employee`. Do not use production customer or card data. The local API proxy keeps requests on relative `/api/...` paths.

Run the frontend checks from the repository root:

```powershell
npm --prefix 'bank\frontend' test
npm --prefix 'bank\frontend' run lint
npm --prefix 'bank\frontend' run build
```

Or run `npm test`, `npm run lint` and `npm run build` from `bank/frontend`.

## Tests

- `src/api/employeeApi.test.js`: employee login/password/MFA and customer directory API contracts, no-store request options, bearer/step-up/idempotency headers and error parsing.
- `account/controller/AccountDepositFlowTest`: positive employee deposit, amount/currency validation, authorization, TOTP replay, idempotent retry, audit and concurrent deposits.
- `src/lib/display.test.js`: short-value preservation and safe shortening of long identifiers.
- `src/lib/route.test.js`: employee portal route matching and payment route regression coverage.
- The existing Node test suite, ESLint and Vite production build cover the frontend source. No React DOM/browser E2E test is configured; perform the local manual login/MFA and admin/employee screen smoke test above.
- Backend endpoint flows remain covered by `EmployeeSecurityFlowTest`, `EmployeeMfaFlowTest`, `AdminEmployeeFlowTest`, `EmployeeAccountFlowTest` and `BusinessAndMerchantFlowTest`.