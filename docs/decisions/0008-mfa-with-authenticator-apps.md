# 0008: MFA with authenticator apps (TOTP)

- **Status:** Accepted
- **Date:** 2026-11-29
- **Author:** team
- **Affects:** PSP, bank

## Context

The spec requires MFA via authenticator apps (Google or Microsoft) under PCI DSS requirement 8. The data model has `mfaSecretRef` on `PspUser` and `BankCustomer`.

## Decision

- The second factor is a TOTP code (RFC 6238) from an authenticator app such as Google Authenticator. There is no SMS or email fallback.
- Use 6 digits, a 30 s period and SHA-1, the parameters Google Authenticator supports.
- Enrollment: the backend generates a random secret and shows it as an `otpauth://` QR code. The user confirms enrollment with a valid code before MFA is turned on.
- The secret is stored encrypted (`mfaSecretRef`), never logged and never returned after enrollment.
- Verification accepts ±1 time step for clock drift, rejects reuse of an already accepted code, and limits failed attempts.

## Alternatives considered

- SMS or email codes: the spec asks for authenticator apps, and these channels are weaker.

## Consequences

A TOTP library or a small RFC 6238 implementation must be chosen. Whichever is used must be covered by tests against the RFC 6238 test vectors. Account recovery when a user loses their device is not designed yet.
