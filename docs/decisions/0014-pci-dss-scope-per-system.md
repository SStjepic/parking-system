# 0014: PCI DSS scope per system

- **Status:** Proposed
- **Date:** 2026-11-30
- **Author:** student 3
- **Affects:** all systems

## Context

The spec ("Bezbednost", p. 5) asks us to study PCI DSS v4.0.1, "pick out the relevant requirements" and implement controls for requirements 3, 4 and 7 (complete), 8 (with MFA through an authenticator app) and 10. It names no system. It stresses card data, strong authentication **for administrative and service functions**, secure communication between the systems, logging transaction events, protecting secrets and API keys, and preventing unauthorized changes to amounts and statuses. HTTPS is mandatory (p. 6). PCI DSS is a joint KO task. For a one-person team it is narrowed to "the requirements related to payment via the bank", so the focus is the payment path.

Without a written scope, docs cited PCI requirements for systems they don't apply to. The parking meta plan required PCI 8.3.6 (12-character passwords) for parking users, who are consumers in a system that never sees card data. [ADR 0008](0008-mfa-with-authenticator-apps.md) had already left MFA out of parking for the same reason, so the docs contradicted each other.

## Decision

Each requirement applies where the table says. "Out of scope" means that system implements no control under that requirement and doesn't claim one.

| Req | Bank | PSP | Parking |
| --- | --- | --- | --- |
| 3 Stored account data | **In scope.** PAN encrypted plus a lookup hash, masked display, no CVV ever, key management ([ADR 0006](0006-card-data-storage.md)) | Stores no card data. Shown by design, no controls. | Never receives card data. Out of scope. |
| 4 Transmission | In scope | In scope | In scope (browser ↔ parking, parking ↔ PSP, webhooks) |
| 7 Access control | In scope | In scope (roles `SUPER_ADMIN`, `MERCHANT`, deny by default) | In scope: deny by default, users reach only their own vehicles, sessions and orders |
| 8 Authentication | In scope for staff, admin and customer logins (MFA, [ADR 0008](0008-mfa-with-authenticator-apps.md)) | In scope for admin and client portal users (MFA, forced password change, password policy, lockout) | **Only 8.6:** service credentials (the PSP API key, the webhook secret) come from secrets and are never in code or logs. Parking user accounts are consumer accounts and are **out of scope**. |
| 10 Logging | In scope | In scope | In scope: logins, and every session and order status change |

Rules:

- A control may cite PCI DSS as its reason only if this table puts that requirement in that system's scope. Anything else is labeled **hardening** in code comments, docs and `docs/security/pci-dss.md`.
- **Parking user passwords** follow consumer-account practice (OWASP ASVS 5.0 V6.2, NIST SP 800-63B):
  - at least 8 characters
  - no composition rules (letter/digit/symbol), since both sources advise against them
  - at most 72 bytes in UTF-8, because BCrypt rejects longer input
  - stored with BCrypt (AGENTS.md, all systems)
- **Parking lockout** (10 failures → 30 min) stays as brute-force hardening. It doesn't count as PCI 8.3.4.
- PSP and bank logins follow PCI 8.3 in full: 8.3.6 (12+ characters, letters and digits), 8.3.4 (lockout) and 8.2.8 (15 min idle timeout).

Before this becomes `Accepted`, check the consumer-account exclusion against the PCI DSS v4.0.1 text (Requirement 8 overview / applicability notes), and record the exact section here.

## Alternatives considered

- Apply every requirement to every system: it contradicts ADR 0008 and the spec's "pick out the relevant requirements". It also puts admin-grade rules on consumer logins, and it hides where the real card-data controls are.
- Decide per feature: that's how the 12-character rule got into parking. The scope has to be in one place.

## Consequences

- `docs/security/pci-dss.md` lists controls only under in-scope requirements. Out-of-scope hardening goes in a separate section.
- Feature plans that cite a PCI requirement check this table first.
- Parking's password rule is relaxed to 8 characters with no composition rule. OWASP ASVS strongly recommends 15 characters and NIST SP 800-63B rev. 4 requires 15 for single-factor passwords, so raise the minimum if a reviewer asks for that bar. It's a one-line change.
- Students 1, 2 and 4 must agree before this becomes `Accepted`.
