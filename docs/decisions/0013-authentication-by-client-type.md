# 0013: Authentication by client type

- **Status:** Proposed
- **Date:** 2026-11-30
- **Author:** student 3
- **Affects:** all systems

## Context

The three systems are independent but should keep structurally parallel scaffolds, so a fix to `SecurityConfig` can be applied everywhere. They serve different kinds of callers: people in browsers (parking UI, PSP dashboard, bank web UI), other systems, and the bank's native mobile app ([ADR 0007](0007-bank-mobile-app-react-native.md)). PCI DSS req. 8 asks for MFA on the PSP and bank ([ADR 0008](0008-mfa-with-authenticator-apps.md)), re-authentication after 15 minutes idle (8.2.8), and the ability to revoke access promptly.

## Decision

| Caller | Mechanism |
| --- | --- |
| A person in a browser | Spring Security server session: `HttpOnly`, `SameSite=Lax` cookie (`Secure` once on HTTPS), CSRF protection with Spring Security's cookie-based token for SPAs, session ID changed on login, 15 min idle timeout (parking: 60 min, its consumer accounts are outside req. 8 per [ADR 0014](0014-pci-dss-scope-per-system.md), and a user paying at the PSP for up to 30 min should come back logged in), logout invalidates the session. |
| Another system | API key or HMAC signatures, no session (see AGENTS.md and the API contracts). |
| A native app (bank mobile) | Tokens. Details are up to the bank owner. |
| A buyer on a payment page (PSP method selection, bank card form) | No login. The one-time, time-limited URL is the credential. |

- Passwords use Spring Security's `PasswordEncoder` (BCrypt).
- A system that runs more than one instance stores sessions in its own DB with Spring Session JDBC, so a login survives another instance failing. This applies to the PSP from the start (high availability is required).
- The bank backend, which serves both web and mobile, uses two filter chains split by path (sessions for web, tokens for mobile).
- Multi-step logins (password, then TOTP, or must-change-password on first login) keep their intermediate state in the server session.

## Alternatives considered

- JWT for browser UIs: no revocation before expiry without a denylist, tokens in `localStorage` can be stolen through XSS, and putting them in a cookie brings back CSRF and removes the main difference. It means more code (issuing, keys, refresh) and more ways to get it wrong. Its benefits (stateless, non-browser and cross-domain clients) don't apply to same-origin SPAs.
- An external identity provider (Keycloak): an extra service to run, and the course expects the req. 8 controls to be implemented by the team.
- Tokens for both bank web and mobile: one mechanism, but weaker browser security.
- Sticky sessions instead of a shared session store: every user on a failed instance is logged out, which is the failure performance scenario 4 tests.

## Consequences

- The parking system adopts the browser row now. It needs no MFA ([ADR 0008](0008-mfa-with-authenticator-apps.md) covers only the PSP and the bank).
- The PSP adds Spring Session JDBC (one dependency, one migration). The parking system and the bank add it only when they run several instances.
- Students 1 and 4 must agree before this becomes `Accepted`.
