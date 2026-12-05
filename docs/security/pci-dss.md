# PCI DSS v4.0.1 controls

The spec requires the complete requirements 3, 4 and 7, plus requirements 8 (with MFA through an authenticator app) and 10. Add a row for each control as you implement it.

**Scope:** [ADR 0014](../decisions/0014-pci-dss-scope-per-system.md) says which requirement applies to which system. Add a row only where it puts the requirement in scope. Controls outside that scope go under [Hardening outside PCI DSS scope](#hardening-outside-pci-dss-scope), not under a requirement.

- **Status:** `planned`, `partial` or `done`.
- **Where:** the code path or config that implements it, so a reviewer can check it.

## Requirement 3: Protect stored account data

| Sub-req | Control | System | Where | Status |
| --- | --- | --- | --- | --- |
| 3.3 | CVV/security code is never stored, not even temporarily or in logs ([ADR 0006](../decisions/0006-card-data-storage.md)) | Bank | No CVV database field; however `bank/.../seed/DevDataSeeder.java#printTestCards` logs synthetic CVV values in the dev profile. Remove that output before claiming compliance. | partial |
| 3.4 | PAN is masked when displayed (last 4 digits only) | Bank | `bank/.../card/model/Card.java` stores `last4`; `crypto/PanMasker.java` and `audit/service/AuditSanitizer.java` mask PANs, but `DevDataSeeder#printTestCards` prints synthetic full PANs. | partial |
| 3.5 | PAN is stored encrypted, with a separate hash for lookup | Bank | `crypto/service/EncryptionService.java` (AES-GCM), `crypto/service/PanHashService.java` (keyed HMAC-SHA256), `card/model/Card.java` | done |
| 3.6–3.7 | Encryption key management (where keys live, rotation, access) | Bank | Separate 32-byte environment keys in `application.properties`; `crypto/guard/DevKeyGuard.java` rejects known development keys outside `dev`/`test`. No key-rotation lifecycle is documented or implemented. | partial |

## Requirement 4: Strong cryptography during transmission

| Sub-req | Control | System | Where | Status |
| --- | --- | --- | --- | --- |
| 4.2 | All traffic, external and between systems, uses HTTPS/TLS 1.2+ with trusted certificates | all | | planned |

## Requirement 7: Restrict access by business need to know

| Sub-req | Control | System | Where | Status |
| --- | --- | --- | --- | --- |
| 7.2 | Role-based access, deny by default (PSP: `SUPER_ADMIN`, `CLIENT`) | PSP | | planned |
| 7.2 | Users/callers can access only resources in their scope | Parking, Bank | Parking vehicles: `parking_system/.../vehicle/VehicleRepository.java` (`findByIdAndUserIdAndDeletedFalse`, `findByUserIdAndDeletedFalseOrderByLicensePlate`), `VehicleService`, `VehicleControllerTests`. Parking checkout: the vehicle is loaded by ID and user (`findLockedByIdAndUserIdAndDeletedFalse`), idempotency keys are scoped per user (`UNIQUE (user_id, idempotency_key)`), `CheckoutControllerTests#otherUsersVehicleIs404`, `#sameKeyOtherUserCreatesOwnOrder`. Bank PSP calls: `bank/.../auth/filter/PspAuthenticationFilter.java`, `payment/service/PaymentStatusService.java` and `PaymentReversalService.java` scope transactions to the authenticated merchant; bank customer/account access controls are not implemented. | partial |
| 7.2 | Deny by default: every endpoint except register, login, CSRF bootstrap, health and `/error` requires login | Parking | `parking_system/.../config/SecurityConfig.java`, `WebSetupTests#deniesAnonymousByDefault`, `ZoneControllerTests#zoneEndpointsRequireLogin`, `QuoteControllerTests#quoteRequiresLogin` | done |

## Requirement 8: Identify users and authenticate access

| Sub-req | Control | System | Where | Status |
| --- | --- | --- | --- | --- |
| 8.3 | Passwords hashed with BCrypt/Argon2, with a password policy | Bank, PSP | | planned |
| 8.3.5 | Forced password change on a new PSP client's first login | PSP | | planned |
| 8.4 | MFA with TOTP from an authenticator app ([ADR 0008](../decisions/0008-mfa-with-authenticator-apps.md)) | PSP, Bank | | planned |
| 8.6 | Merchant API keys and service credentials are protected at rest and never exposed in code or logs | Bank, PSP, Parking | Bank encrypts merchant HMAC keys at rest with `crypto/service/EncryptionService.java`; Parking reads its PSP API key only from the `PSP_API_KEY` env var (empty by default, never in the repo), sends it only as `Authorization: Bearer` to the configured PSP and doesn't follow redirects (`payment/client/PspClient.java`, `spring.http.clients.redirects`); it never logs the key, the header or bodies (`PspClientTests` checks log output and exception messages). PSP controls remain to be documented. Merchant-key provisioning/rotation is not yet a production workflow. | partial |

## Requirement 10: Log and monitor all access

| Sub-req | Control | System | Where | Status |
| --- | --- | --- | --- | --- |
| 10.2 | Audit log of logins, admin actions and transaction status changes (actor, action, resource, IP, time) | PSP, Bank, Parking | Bank payment path: `bank/.../audit/service/AuditService.java`, `audit/model/AuditAction.java`, table `audit_event` (init, authentication failures, card submission, reserve/failure, expiry, reversal, status query and callback outcomes); bank staff/customer login and administration are not implemented. Parking logins, failures, lockouts, logouts and registrations: `parking_system/.../audit/AuditService.java`; parking session and order status changes: `parking_system/.../session/model/ParkingOrder.java` and `ParkingSession.java` (every status method returns its `StatusHistory` row), table `status_history` (resource, old/new status, reason, actor user or `NULL` for the system, time; written in the same transaction as the change; no IP), `CheckoutControllerTests#writesStatusHistory`. | partial |
| 10.3 | Audit logs are protected from modification (append-only) | PSP, Bank | | planned |

## Hardening outside PCI DSS scope

Good practice in systems or for accounts that ADR 0014 places outside a requirement. Don't cite these as PCI controls.

| Control | System | Where | Status |
| --- | --- | --- | --- |
| Consumer passwords: BCrypt; at least 8 characters, no composition rules, at most 72 bytes (OWASP ASVS V6.2); identical response for every login failure | Parking | `auth/dto/RegisterRequest.java`, `auth/AuthService.java`, `AuthControllerTests` | done |
| Lockout after 10 failed logins for 30 min (brute-force protection) | Parking | `auth/LoginAttemptService.java`, `user/User.java`, `AuthControllerTests` | done |
| Server session: 15 min idle timeout, new session ID on login, logout invalidates it, `HttpOnly` + `SameSite=Lax` cookie, CSRF tokens ([ADR 0013](../decisions/0013-authentication-by-client-type.md)) | Parking | `application.properties` (`server.servlet.session.*`), `config/SecurityConfig.java`, `AuthController#login`, `AuthSessionCookieTests` | done |

## Not covered by the spec's scope

Other requirements (1, 2, 5, 6, 9, 11, 12) are out of scope for the project, unless the team decides otherwise.
