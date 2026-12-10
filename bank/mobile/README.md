# Bank mobile

Expo Go SDK58 bank client for iOS/Android. All login, MFA, account and IPS operations use the backend. Complete first password change and authenticator enrollment on the bank `/customer` portal before mobile sign-in. No native registration, enrollment QR or runtime mock mode.

Use Node24, run `npm ci`, set `EXPO_PUBLIC_BANK_API_URL` (ending in `/api`) and `EXPO_PUBLIC_BANK_WEB_URL` in ignored `.env.local`, then `npm start` (8084). Both bank addresses must be reachable from the phone; Metro tunneling does not expose them.

Run `npm test`, `npm run lint`, `npm run typecheck`, `npm run build`. See [feature guide](../../docs/features/bank-mobile.md) and [IPS guide](../../docs/features/bank-ips.md) for setup, seed and limitations. Active Serbian UI content is in `src/content/sr.json`; `en.json` is retained. Language is selected by static imports; there is no language switch.
