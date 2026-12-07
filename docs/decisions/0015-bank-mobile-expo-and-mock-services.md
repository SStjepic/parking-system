# 0015: Bank mobile scaffold uses Expo Go and replaceable local services

- **Status:** Accepted; visible demo-label rule superseded by [ADR 0016](0016-bank-mobile-english-content.md); web-preview portions superseded by [ADR 0017](0017-bank-mobile-native-platforms-only.md)
- **Date:** 2026-12-01
- **Author:** student 4
- **Affects:** bank mobile app

## Context

The mobile UI must be usable before the bank API exists. The user selected Expo Go, MFA in the initial scaffold, clean screens and minimal service replacement code.

## Decision

- Put the Expo SDK 58 / TypeScript app in `bank/mobile`. Use Expo Router Stack and protected routes, React Context, React Native styles, `expo-camera` and `expo-secure-store`.
- Use typed `AuthService` and `PaymentsService` contracts. `src/services/index.ts` selects the local implementations. Later API adapters implement the same contracts; no DI container or runtime mock switch.
- Mock password, MFA enrollment/verification, session restoration, preview, confirmation and status queries. Display the demo mode on every screen. No backend or external API calls.
- Keep only the demo session token in SecureStore on native. Web preview uses memory only. MFA challenges, payment previews and fixture state are in memory.
- Mock tokens and fixed MFA codes are deliberately non-secure fixtures. Production authentication remains subject to the bank contract and ADR 0013, which stays Proposed.
- Use Node's built-in test runner for pure TypeScript services, compiled with a separate test tsconfig. ESLint and Expo's ESLint config are development dependencies for the required lint check.

## Alternatives considered

- Inline mocks in screens: switching to HTTP would change every screen.
- DI frameworks or repositories: unnecessary for two replaceable services.
- Real local TOTP validation: the bank backend must own the authentication decision, not the mobile client.

## Consequences

The scaffold is not a bank payment implementation or a completed PCI DSS/MFA control. Backend integration, real TOTP enrollment/verification, IPS validation and PSP notifications remain separate work.
