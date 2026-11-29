# Open questions

These are unresolved design questions and known gaps. When one is resolved, delete it here and record the outcome in an ADR or contract. Each entry names the area and who is affected.

## Parking ↔ PSP contract (blocks payment integration)

- **Init transaction:** endpoint, request fields (Table 1 minus the URLs the PSP already stores per client), response (`pspTransactionId` and redirect URL), error codes. Affects: student 3, all payment methods.
- **Webhook:** payload (`merchantOrderId`, `pspTransactionId`, status, amount, currency, `globalTransactionId`, timestamp), status values, expected response, retry policy. Affects: student 3, all payment methods.
- **Webhook signing:** `Client` only stores `apiKeyHash`, and a hash can't be used to sign. Add a per-client webhook secret (e.g. `webhookSecretRef`), or choose another mechanism.
- **Status query:** the parking system must be able to ask the PSP for a transaction's final status (special case 5, delayed confirmation). This call is not in the diagrams yet. Affects: student 3, student 4.
- **Refund request:** the sequence diagrams send "Zahtev za refund", but its contract is undefined. Affects: student 3, student 2, all payment methods.

## Parking data model

- Status names differ between the sequence diagrams and the data model. The diagrams say "ParkingOrder PENDING_PAYMENT" and `REFUND_REQUIRED`, while the model's `OrderStatus` has `CREATED` and `REFUND_PENDING`. Webhooks can report `ERROR` and `EXPIRED`, which have no `OrderStatus` yet. Pick one set of values and update the diagrams.
- `ParkingOrder` is missing `version` (concurrent duplicate webhooks), `updatedAt`/`paidAt` and `merchantTimestamp` (Table 1).
- Abandoned payments: what moves a `PENDING_PAYMENT` session to `CANCELLED` when no webhook ever arrives? Options are a timeout job, the status query, or both.
- Pricing rules:
  - How is a session priced when it spans two tariff windows?
  - What happens outside the charging hours?
  - Is the duration restricted to fixed steps?
  - `currency` is on both `ParkingZone` and `Tariff`. Keep one.
- Who manages zones and tariffs? Flyway seed data, or an admin role on `User`?

## Bank mobile app (React Native)

- Location in the repo (e.g. `bank/mobile/`), Expo or bare React Native, and how it runs in the dev setup.
- How a device or emulator reaches the bank backend. It runs outside Docker and needs the host's IP rather than `localhost`, and HTTPS later.
- Who can log in, and whether MFA applies to the mobile login.

## MFA

- Account recovery when a user loses their authenticator device.

## Other

- No sequence diagram exists for parking extension, including payment confirmed after the session has already expired. The spec requires this rule to be justified with a sequence diagram. Affects: student 2.
- The editable `.drawio` source of the diagrams lives outside the repo. Commit it to `docs/diagrams/`.
