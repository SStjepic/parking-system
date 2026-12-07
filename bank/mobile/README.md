# Bank mobile

Standalone Expo Go scaffold for the bank customer's QR payment flow. All auth, MFA and payment responses are local fixtures. No backend connection or real money movement.

Use Node 24, then `npm ci` and `npm start` here. Metro runs on port 8084. Supported platforms are iOS and Android; open the project in Expo Go on your phone. `npm run android` and `npm run ios` select the corresponding development target.

Demo login: `ana@example.com` (MFA verification) or `marko@example.com` (MFA setup); password `demo-password`, code `123456`.

See [feature documentation](../../docs/features/bank-mobile.md) for flows, QR payloads, checks, limitations and the service replacement point. Colors and spacing: `src/theme/tokens.ts`. Provider selection: `src/services/index.ts`.

Edit `src/content/en.json` for all English UI text and validation/error messages. Sample customers and payment data live directly in `src/services/mock.ts`. `app.config.js` also reads the app name and camera permission from the content file. Restart Expo after changing app metadata. Credentials and mock behavior remain documented here; screens omit demo labels and login hints.

Checks: `npm test`, `npm run lint`, `npm run typecheck`, `npm run build`. Build exports JavaScript/assets for both iOS and Android, not installation packages. The archived Expo template (`example/`) and web support have been removed. `assets/` contains the configured application icons and splash image; `.expo/`, `.test-build/`, `dist/` and `node_modules/` are ignored generated directories.
