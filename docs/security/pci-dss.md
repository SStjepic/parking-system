# PCI DSS v4.0.1 controls

The spec requires the complete requirements 3, 4 and 7, plus requirements 8 (with MFA through an authenticator app) and 10. Add a row for each control as you implement it.

- **Status:** `planned`, `partial` or `done`.
- **Where:** the code path or config that implements it, so a reviewer can check it.

## Requirement 3: Protect stored account data

| Sub-req | Control | System | Where | Status |
| --- | --- | --- | --- | --- |
| 3.3 | CVV/security code is never stored, not even temporarily or in logs ([ADR 0006](../decisions/0006-card-data-storage.md)) | Bank | | planned |
| 3.4 | PAN is masked when displayed (last 4 digits only) | Bank | | planned |
| 3.5 | PAN is stored encrypted, with a separate hash for lookup | Bank | | planned |
| 3.6–3.7 | Encryption key management (where keys live, rotation, access) | Bank | | planned |

## Requirement 4: Strong cryptography during transmission

| Sub-req | Control | System | Where | Status |
| --- | --- | --- | --- | --- |
| 4.2 | All traffic, external and between systems, uses HTTPS/TLS 1.2+ with trusted certificates | all | | planned |

## Requirement 7: Restrict access by business need to know

| Sub-req | Control | System | Where | Status |
| --- | --- | --- | --- | --- |
| 7.2 | Role-based access, deny by default (PSP: `SUPER_ADMIN`, `CLIENT`) | PSP | | planned |
| 7.2 | Users can access only their own resources (vehicles, sessions, accounts) | Parking, Bank | | planned |

## Requirement 8: Identify users and authenticate access

| Sub-req | Control | System | Where | Status |
| --- | --- | --- | --- | --- |
| 8.3 | Passwords hashed with BCrypt/Argon2, with a password policy | all | | planned |
| 8.3.5 | Forced password change on a new PSP client's first login | PSP | | planned |
| 8.4 | MFA with TOTP from an authenticator app ([ADR 0008](../decisions/0008-mfa-with-authenticator-apps.md)) | PSP, Bank | | planned |
| 8.6 | Merchant API keys and service credentials are stored hashed or as secrets, never in code | PSP, Parking | | planned |

## Requirement 10: Log and monitor all access

| Sub-req | Control | System | Where | Status |
| --- | --- | --- | --- | --- |
| 10.2 | Audit log of logins, admin actions and transaction status changes (actor, action, resource, IP, time) | PSP, Bank, Parking | | planned |
| 10.3 | Audit logs are protected from modification (append-only) | PSP, Bank | | planned |

## Not covered by the spec's scope

Other requirements (1, 2, 5, 6, 9, 11, 12) are out of scope for the project, unless the team decides otherwise.
