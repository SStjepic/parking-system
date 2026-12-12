# Bank mobile application

- **Owner:** student 4
- **Status:** Bank customer authentication and IPS integrated; physical device checks remain required
- **Platforms:** Expo Go SDK58, iOS and Android

## Flow

An employee provisions a customer. The customer completes temporary-password change and TOTP enrollment at the bank `/customer` web portal, then signs in on native using password and TOTP. Mobile never displays enrollment QR/secrets and has no registration screen.

The home screen reads existing customer profile/accounts. Scanner validates IPS structure locally, backend verifies the stored purchase, confirmation reserves funds and result queries read the same payment. Network ambiguity retains the original request key. API details: [customer](../api/bank-customer.md), [IPS](../api/bank-ips.md).

## Configuration and run

Use Node24. From `bank/mobile`, run `npm ci` and create an ignored `.env.local` with:

```text
EXPO_PUBLIC_BANK_API_URL=http://<reachable-host>:8081/api
EXPO_PUBLIC_BANK_WEB_URL=http://<reachable-host>:5171
```

Then `npm start` (Metro port8084) and open compatible Expo Go. Restart Metro after changing configuration. The phone must reach both bank origins separately from Metro; localhost on a physical phone identifies the phone. Compose publishes loopback by default; expose a chosen development interface deliberately or use a reachable HTTPS gateway. An Expo tunnel only exposes Metro. Production communication uses HTTPS.

## Session and verification

Only full accessToken/expiresAt are saved in SecureStore; MFA tokens stay in memory. Restore and foreground checks verify the real backend session. Logout is local because the bank API has no logout endpoint. No runtime mocks, fixture buttons, hardcoded MFA codes or simulated credentials remain.

Active Serbian content: `src/content/sr.json`. English `en.json` is retained with the same keys; language selection is static. Fixtures belong in tests. Run `npm test`, `npm run lint`, `npm run typecheck`, `npm run build`. Start Expo once after route changes to regenerate ignored route types. Build exports JS/assets for iOS/Android, not installation packages. Camera and SecureStore require a physical-device check.
