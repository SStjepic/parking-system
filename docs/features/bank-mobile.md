# Bank mobile scaffold

- **Owner:** student 4
- **Systems:** bank mobile (`bank/mobile`)
- **Status:** In progress (standalone scaffold implemented; bank integration pending)
- **Spec:** QR payment, buyer-bank mobile app with customer login, scan and payment; authentication/MFA

Supported platforms: iOS and Android only ([ADR 0017](../decisions/0017-bank-mobile-native-platforms-only.md)). The archived `example/` template and web-specific code, configuration and assets were removed.

## Scope

Implemented: Expo Go app, sign-in, MFA setup placeholder and verification, protected routes, session storage, home with customer/account, physical-device QR scanner, payment preview/confirmation/result, common error/loading components and three local payment scenarios.

Presentation: English-only copy lives in `bank/mobile/src/content/en.json`, including the neutral name `Bank`, permission text and error messages. `app.config.js` uses this JSON for native metadata. No demo banner, credentials or fixed-code hints are shown on screens; the three transaction-check buttons remain. This presentation change does not change the mock behavior ([ADR 0016](../decisions/0016-bank-mobile-english-content.md)).

Sample customer and payment data is defined directly in `src/services/mock.ts`, separately from UI copy.

Not implemented: bank HTTP integration, real TOTP enrollment/verification, IPS generator/validator, currency conversion, account balance/debit/reservation, bank → PSP callbacks, parking activation, refunds or complete PCI DSS controls. Real IPS codes are deliberately rejected by the fixture-only service.

## Flow

`Sign-in → MFA setup or verification → Home → Scan/demo fixture → Preview → Confirm → Result/status query`.

- Ana already has demo MFA; Marko needs setup. The setup screen contains verification instructions, not a working Authenticator QR/key.
- Camera supports QR only. It stops after one scan and unmounts when the screen loses focus. Denied permission offers a permission request or system settings.
- Home offers transaction shortcuts to exercise the three local payment scenarios without scanning.
- Late confirmation remains `PENDING` until a status query at least five seconds after confirmation. It then becomes `SUCCESS`. No automatic resubmission.

## Rules and validation

See [ADR 0015](../decisions/0015-bank-mobile-expo-and-mock-services.md) and the [draft service contract](../api/bank-mobile.md).

- Password success returns only a five-minute MFA challenge. Five wrong demo codes invalidate it. MFA success consumes the challenge and issues a 15-minute demo session.
- SecureStore stores only the token on both platforms. Session expiry is checked on restore, foregrounding, timer expiry and service access.
- Account ownership and one-confirmation-per-preview are simulated in the service. Reusing a request ID for another preview is rejected.
- Drafts and results are in memory and reset with the mock service. Demo tokens can be restored after a native reload until expiry, but are parseable fixture tokens, not cryptographically verified credentials. Logout revocation and enrollment state are process-local and reset on a cold reload.
- No real credentials, MFA secrets, card data or balances are stored. Do not use this authentication adapter outside demo development.

## How to try it locally

Use Node 24 and Expo Go compatible with SDK 58. From `bank/mobile`:

```sh
npm ci
npm start
```

Expo uses port 8084 to avoid the bank backend on 8081. The phone and computer must be reachable on the same network. No backend or Docker services are needed. Test camera scanning on a physical iOS or Android device using Expo Go.

| Account | Password | MFA code | Flow |
| --- | --- | --- | --- |
| `ana@example.com` | `demo-password` | `123456` | existing MFA |
| `marko@example.com` | `demo-password` | `123456` | MFA setup on first login in this process |

Home has shortcuts for success, insufficient funds and delayed confirmation. To test the actual camera, encode one of these **demo-only, non-IPS** payloads as a QR on another screen:

```text
SEP-DEMO:SUCCESS
SEP-DEMO:FAILED
SEP-DEMO:PENDING
```

Any other payload produces the invalid/unsupported QR error. The demo does not declare these payloads to be IPS-compatible.

## Tests

```sh
npm test
npm run lint
npm run typecheck
npm run build
```

`tests/services.test.cjs` covers credential failure, incomplete authentication, MFA step/expiry/attempt limits/reuse, logout, ownership, duplicate/concurrent confirmations, request conflicts, failure/pending outcomes and expiry. Uses an injected clock and no network.

`build` exports JavaScript/assets for both configured platforms (iOS and Android), not an APK/IPA. Expo generates route types during `npm start`; run it once before standalone type checking in a fresh checkout. Previous browser checks covered the scaffold before web support was removed; native camera permissions and SecureStore require device verification.

## Backend integration

Implement API adapters against the agreed bank contract and replace exports in `src/services/index.ts`. Keep screens on the typed application contracts. The phone must reach the bank API separately from Metro: the current Compose binding is localhost-only, and an Expo tunnel does not expose the bank backend. Future communication must use HTTPS as required by the spec.
