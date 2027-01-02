# Documentation

This folder is the single place for design knowledge. Read the relevant docs before working on a feature, and update them as part of the same change. Write so a teammate, or their AI agent, can pick up your work without asking you.

## Map

| Path                                | What goes there                                                                                   | Who updates it                                           |
| ----------------------------------- | ------------------------------------------------------------------------------------------------- | -------------------------------------------------------- |
| `SEP - Specifikacija 2026_2027.pdf` | Course specification (Serbian). The source of truth for requirements.                             | Nobody                                                   |
| `diagrams/`                         | Exported system design, data model and sequence diagrams. Re-export after editing.                | Anyone, after team agreement                             |
| `architecture.md`                   | How the three systems fit together: responsibilities, payment flow, identifiers, trust boundaries | Anyone, when the big picture changes                     |
| `decisions/`                        | Architecture Decision Records (ADRs): one file per decision, and why                              | Whoever makes the decision                               |
| `api/`                              | Cross-system API contracts (requests, responses, auth, errors, retries)                           | The provider side. Changes are agreed with the consumer. |
| `features/`                         | One doc per feature: scope, flows, rules, edge cases, how to test                                 | The feature owner                                        |
| `security/pci-dss.md`               | PCI DSS requirement → implemented control → where in the code                                     | Whoever implements a control                             |
| `open-questions.md`                 | Unresolved questions and known design gaps                                                        | Anyone                                                   |

Add a new folder only when an existing one clearly doesn't fit, for example `performance/` once load tests start.

## Team and ownership

This is a 4-member team. The split follows "Kontrolne tačke" in the spec.

| Area                                               | KT1       | KO        | Owner |
| -------------------------------------------------- | --------- | --------- | ----- |
| Design, data model, sequence diagrams              | all       |           | team  |
| PSP dashboard (client + admin portal)              | student 1 |           |       |
| Card payment + payment form validation             | student 2 |           |       |
| Parking system + parking session activation        | student 3 |           |       |
| QR code payment (IPS NBS) + bank mobile app        | student 4 |           |       |
| PayPal payment                                     |           | student 1 |       |
| Parking session extension + expiry notifications   |           | student 2 |       |
| Crypto payment                                     |           | student 3 |       |
| Special cases 1–8                                  |           | student 4 |       |
| Performance tests (1 scenario each)                |           | everyone  |       |
| Security (PCI DSS), high availability, PSP scaling |           | all       | team  |

Fill in the owner names. A feature doc names its owner, too.

## How to write docs

- **English, Markdown, short.** Use tables and lists over prose. Link to code paths instead of copying code.
- **Name files** in lowercase kebab-case: `features/crypto-payment.md`, `api/parking-psp.md`.
- **Start from the template** in each folder (`template.md`). Delete sections that don't apply. Don't leave empty headings.
- **Keep docs true.** A doc that disagrees with the code is a bug. Fix whichever one is wrong in the same PR.
- **Diagrams:** commit the editable `.drawio` source next to the exported PNG, so others can edit them.

### Decisions (`decisions/`)

Write an ADR when you choose between real alternatives that others will build on or could question later. Examples: a protocol, a data ownership rule, a status model, a security mechanism, a library. Small implementation details don't need one.

- Name the file `NNNN-short-title.md`, using the next free number. Copy `decisions/template.md`.
- The status is `Proposed` while under discussion and becomes `Accepted` once the team agrees.
- Don't rewrite an accepted ADR. To change it, write a new one with status `Accepted` and set the old one to `Superseded by NNNN`.

### API contracts (`api/`)

Every HTTP API that another system calls has a contract file, written _before_ implementation, which both sides implement against. Examples: parking → PSP init, PSP → parking webhook, PSP → bank, PSP → plugin. Copy `api/template.md`. Breaking changes need the consumer owner's agreement and a note in the PR.

### Features (`features/`)

Create a feature doc when you start a feature, and keep it current until the feature is done. It is the handover document: what is built, what isn't, which rules apply, and how to try it locally. Copy `features/template.md`.

## Index

### Decisions

- [0001: Systems reference each other only by business identifiers](decisions/0001-business-identifiers-between-systems.md)
- [0002: One parking order per PSP transaction; sessions activate only on confirmed payment](decisions/0002-parking-order-per-transaction.md)
- [0003: Idempotent transaction initialization](decisions/0003-idempotent-transaction-init.md)
- [0004: Payment methods are plugin services](decisions/0004-payment-methods-as-plugins.md) (Superseded by 0033)
- [0005: Status notifications use a retrying outbox](decisions/0005-status-notifications-outbox.md)
- [0006: Card data storage](decisions/0006-card-data-storage.md)
- [0007: Bank mobile app uses React Native](decisions/0007-bank-mobile-app-react-native.md)
- [0008: MFA with authenticator apps (TOTP)](decisions/0008-mfa-with-authenticator-apps.md)
- [0009: Parking checkout uses a client idempotency key](decisions/0009-checkout-idempotency-key.md)
- [0010: Parking session and order lifecycle](decisions/0010-parking-session-and-order-lifecycle.md)
- [0011: Parking pricing](decisions/0011-parking-pricing.md)
- [0012: Time handling in the parking system](decisions/0012-time-handling.md)
- [0013: Authentication by client type](decisions/0013-authentication-by-client-type.md) (Proposed)
- [0014: PCI DSS scope per system](decisions/0014-pci-dss-scope-per-system.md) (Proposed)
- [0015: Authenticate PSP–Bank calls with timestamped HMAC](decisions/0015-timestamped-hmac-for-psp-bank.md) (Proposed)
- [0016: Protect customer identity numbers at rest](decisions/0016-customer-identity-data-protection.md) (Proposed)
- [0017: Separate customer and employee authentication in the Bank](decisions/0017-separate-bank-customer-authentication.md) (Proposed)
- [0018: Separate PSP bank identity from business sellers](decisions/0018-separate-psp-bank-identity-from-sellers.md)
- [0019: Record employee account deposits as credit postings](decisions/0019-employee-account-deposits.md) (Proposed)
- [0020: Separate Bank runtime and migration database roles](decisions/0020-bank-database-runtime-privileges.md)
- [0021: Bank mobile scaffold uses Expo Go and replaceable local services](decisions/0021-bank-mobile-expo-and-mock-services.md) (Superseded by 0025)
- [0022: Bank mobile uses centralized English content](decisions/0022-bank-mobile-english-content.md) (Superseded by 0026)
- [0023: Bank mobile targets iOS and Android only](decisions/0023-bank-mobile-native-platforms-only.md)
- [0024: Reuse bank reservation lifecycle for correlated IPS PR payments](decisions/0024-ips-payment-flow.md) (Superseded by 0025)
- [0025: Integrate native IPS payments with the customer authentication pipeline](decisions/0025-mobile-customer-authentication-integration.md)
- [0026: Use static Serbian mobile content and normal development database initialization](decisions/0026-serbian-mobile-content-and-development-data.md)
- [0027: Merchant API keys and signed webhooks between merchants and the PSP](decisions/0027-parking-psp-authentication.md) (Proposed)
- [0028: Parking payment confirmation: mismatches, overlap and paid time](decisions/0028-parking-payment-confirmation.md)
- [0029: Extension paid before expiry reopens an expired session](decisions/0029-extension-paid-before-expiry.md) (Accepted)
- [0030: Payment status reconciliation](decisions/0030-payment-status-reconciliation.md) (Proposed)
- [0031: Run the initial PayPal checkout inside the PSP](decisions/0031-paypal-checkout-in-psp.md) (Proposed)
- [0032: Rolling deployment of payment plugins](decisions/0032-rolling-deployment-of-payment-plugins.md) (Superseded by 0033)
- [0033: In-process payment strategies](decisions/0033-in-process-payment-strategies.md)

### API contracts

- [PSP → Bank payment API](api/psp-bank.md) (implemented on the Bank side)
- [Bank → PSP payment status callback](api/bank-psp.md) (Bank sender and PSP receiver implemented; merchant delivery pending)
- [Bank customer authentication and self-service API](api/bank-customer.md) (implemented; authentication page at `/customer`, customer data UI out of scope)
- [Bank employee business, merchant and deposit operations API](api/bank-employee-operations.md) (implemented; used by the employee web portal)
- [Bank public currency conversion API](api/bank-public-currency-conversion.md) (implemented; unauthenticated conversion to RSD)
- [Parking → PSP: transaction initialization and full refund](api/parking-psp.md) (implemented for current bank-backed methods; status query remains open)
- [PSP → Parking: signed payment/refund webhooks and return redirect](api/psp-parking.md) (Parking receiver and PSP outbox implemented)
- [PSP → PayPal Orders v2 API](api/psp-paypal.md) (implemented)

### Features

- [Parking sessions, extensions and expiry reminders](features/parking-sessions.md) (student 3 KT1; student 2 KO)
- [Bank card payments](features/bank-card-payment.md) (student 2)
- [Bank business customer and PSP merchant onboarding](features/bank-business-and-psp-onboarding.md) (student 2)
- [Bank personal account opening and card issuance](features/bank-personal-account-and-card-issuance.md) (student 2)
- [Bank customer authentication and self-service API](features/bank-customer-authentication.md) (student 2)
- [Bank employee administration](features/bank-employee-administration.md) (student 2)
- [Bank employee web portal](features/bank-employee-web.md) (student 2)
- [Bank employee account deposits](features/bank-employee-account-deposits.md) (student 2)
- [Bank public currency conversion](features/bank-public-currency-conversion.md) (student 2)
- [PSP merchant onboarding](features/psp-merchant-onboarding.md) (student 1)
- [PSP login](features/psp-login.md) (student 1)
- [PSP merchant integration configuration](features/psp-merchant-integration.md) (student 1)
- [PSP Bank payment integration](features/psp-bank-payment-integration.md) (student 1 and student 2)
- [PayPal checkout](features/paypal-payment.md) (student 1)
- [Parking payment confirmation and return](features/parking-payment-confirmation.md) (student 3)
- [Local Docker and integration configuration](features/local-docker-and-integration-config.md) (team)
