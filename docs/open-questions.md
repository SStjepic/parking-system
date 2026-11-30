# Open questions

These are unresolved design questions and known gaps. When one is resolved, delete it here and record the outcome in an ADR or contract. Each entry names the area and who is affected.

## Parking ↔ PSP contract (blocks payment integration)

- **Init transaction:** endpoint, request fields (Table 1 minus the URLs the PSP already stores per client), response (`pspTransactionId` and redirect URL), error codes. Affects: student 3, all payment methods.
- **Webhook:** payload (`merchantOrderId`, `pspTransactionId`, status, amount, currency, `globalTransactionId`, timestamp), status values, expected response, retry policy. Affects: student 3, all payment methods.
- **Webhook signing:** `Client` only stores `apiKeyHash`, and a hash can't be used to sign. Add a per-client webhook secret (e.g. `webhookSecretRef`), or choose another mechanism.
- **Status query:** the parking system must be able to ask the PSP for a transaction's final status (special case 5, delayed confirmation). This call is not in the diagrams yet. Affects: student 3, student 4.
- **Refund request:** the sequence diagrams send "Zahtev za refund", but its contract is undefined. Affects: student 3, student 2, all payment methods.

Until this contract exists, the parking system implements against the assumptions in [features/parking-sessions.md](features/parking-sessions.md#assumed-psp-contract), including that the PSP expires its own transactions and always sends a final status, and that the webhook carries the PSP's success time.

## Parking

- The spec lists "dozvoljene vremenske intervale" (allowed time intervals) as a zone rule, separately from charging hours. [ADR 0011](decisions/0011-parking-pricing.md) reads it as the duration step (whole hours). Confirm with the teaching assistant. If it means "times when parking is allowed at all", add a window per zone. Affects: student 3.
- The data model and sequence diagrams don't reflect ADRs 0009–0011 yet (order statuses, new `ParkingOrder` fields, `Money`, currency removed from `ParkingZone`). Update and re-export them. Affects: team.
- [ADR 0013](decisions/0013-authentication-by-client-type.md) (browser sessions, Spring Session JDBC for the PSP, tokens for bank mobile) is `Proposed` and needs agreement from students 1 and 4.
- [ADR 0014](decisions/0014-pci-dss-scope-per-system.md) (which PCI DSS requirement applies to which system; parking user accounts are outside req. 8) is `Proposed`. It needs agreement from students 1, 2 and 4, and a check of the consumer-account exclusion against the PCI DSS v4.0.1 text.

## Bank mobile app (React Native)

- Location in the repo (e.g. `bank/mobile/`), Expo or bare React Native, and how it runs in the dev setup.
- How a device or emulator reaches the bank backend. It runs outside Docker and needs the host's IP rather than `localhost`, and HTTPS later.
- Who can log in, and whether MFA applies to the mobile login.

## MFA

- Account recovery when a user loses their authenticator device.

## Other

- No sequence diagram exists for parking extension, including payment confirmed after the session has already expired. The spec requires this rule to be justified with a sequence diagram. Affects: student 2.
- The editable `.drawio` source of the diagrams lives outside the repo. Commit it to `docs/diagrams/`.
