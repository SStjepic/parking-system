# Bank mobile → Bank: proposed application contract

- **Provider:** bank backend (not implemented)
- **Consumer:** bank mobile
- **Status:** Draft
- **Owners:** student 4; shared bank payment behavior agreed with student 2

No HTTP endpoints or token format are agreed. This document records the mobile service boundary, not an existing API. Exact types: [`contracts.ts`](../../bank/mobile/src/services/contracts.ts).

## Authentication

| Operation | Input | Output |
| --- | --- | --- |
| `signIn` | username, password | challenge ID, expiry and `MFA_SETUP` or `MFA_VERIFY`; no full session |
| `confirmMfaEnrollment` | challenge ID, code | full session after enrollment is verified |
| `verifyMfa` | challenge ID, code | full session |
| `restoreSession` | session token | verified session, expiry and customer account |
| `signOut` | session token | session revoked |

Future MFA setup must also obtain the bank-generated provisioning QR/manual key. The scaffold displays an explicit placeholder and a fixed demo code instead. The backend owns TOTP secrets, code checks, throttling and revocation. ADR 0013 is still Proposed.

## Payments

| Operation | Input | Output |
| --- | --- | --- |
| `previewQrPayment` | token, raw QR payload | preview ID, expiry, recipient, amount string, currency, reference, purpose and payer account |
| `confirmPayment` | token, preview ID, stable request ID | payment ID and `PENDING`, `SUCCESS` or `FAILED` |
| `getPaymentStatus` | token, payment ID | current payment |

- Amounts are decimal strings with a currency. The mobile app cannot change the preview's recipient or amount at confirmation.
- The bank derives the payer from the authenticated customer and validates ownership on every call.
- Repeated confirmations must reuse the same request ID; one preview cannot be charged twice.
- A confirmation timeout must be reconciled with the original request, never interpreted as payment failure. Status reads do not submit a new payment.
- Bank → PSP notifications and PSP → parking activation are separate contracts outside this UI scaffold.

## Errors

The adapters translate bank responses to `ServiceError` (`code`, safe user-facing message). Current examples: `INVALID_CREDENTIALS`, `INVALID_CODE`, `CHALLENGE_EXPIRED`, `UNAUTHORIZED`, `INVALID_QR`, `EXPIRED`, `NOT_FOUND`, `CONFLICT`.

## Outstanding agreement

HTTP routes, bearer token issuance/expiry/revocation, enrollment setup response, status lookup after an uncertain confirmation, network timeout behavior and IPS correlation fields must be agreed before implementing the API adapter. Do not infer them from the mock token or demo QR format.
