# Open questions

These are unresolved design questions and known gaps. When one is resolved, delete it here and record the outcome in an ADR or contract. Each entry names the area and who is affected.

## Parking ↔ PSP contract

Initialization is drafted in [api/parking-psp.md](api/parking-psp.md), and the payment status webhook and return redirect in [api/psp-parking.md](api/psp-parking.md). Credentials and signing are in [ADR 0027](decisions/0027-parking-psp-authentication.md).

- **Agreement:** the contract is `Draft` and ADR 0027 `Proposed` until the PSP owner agrees. Confirm who owns the PSP's merchant transaction API (student 1?). Affects: students 1, 2, 3.
- **Status query:** the parking system must be able to ask the PSP for a transaction's final status (special cases 2 and 5). Proposed shape: `GET /api/merchant/transactions/{merchantOrderId}` with the same API key. It is keyed by `merchantOrderId`, because `globalTransactionId` exists only after a successful bank payment. Affects: student 3, student 4.
- **Refund request:** the sequence diagrams send "Zahtev za refund", but its contract is undefined. Proposed shape: a full refund only, `POST /api/merchant/transactions/{merchantOrderId}/refund`, asynchronous, with the outcome sent as a new webhook event type in `psp-parking.md`. Affects: students 2, 3, 4 and all payment methods.

## Parking

- The spec lists "dozvoljene vremenske intervale" (allowed time intervals) as a zone rule, separately from charging hours. [ADR 0011](decisions/0011-parking-pricing.md) reads it as the duration step (whole hours). Confirm with the teaching assistant. If it means "times when parking is allowed at all", add a window per zone. Affects: student 3.
- The data model and sequence diagrams don't reflect ADRs 0009–0011 and 0027 yet (order statuses, new `ParkingOrder` fields, `Money`, currency removed from `ParkingZone`, the encrypted webhook secret on the PSP's `Client`). Update and re-export them. Affects: team.
- [ADR 0013](decisions/0013-authentication-by-client-type.md) (browser sessions, Spring Session JDBC for the PSP, tokens for bank mobile) is `Proposed` and needs agreement from students 1 and 4.
- [ADR 0014](decisions/0014-pci-dss-scope-per-system.md) (which PCI DSS requirement applies to which system; parking user accounts are outside req. 8) is `Proposed`. It needs agreement from students 1, 2 and 4, and a check of the consumer-account exclusion against the PCI DSS v4.0.1 text.

## Bank mobile app (React Native)

- Location in the repo (e.g. `bank/mobile/`), Expo or bare React Native, and how it runs in the dev setup.
- How a device or emulator reaches the bank backend. It runs outside Docker and needs the host's IP rather than `localhost`, and HTTPS later.
- The customer API now permits active individual customers and requires TOTP MFA ([API contract](api/bank-customer.md)); confirm the mobile client's location, dev setup and device-to-backend connectivity when that UI is scoped.

## Bank authentication boundary

- [ADR 0017](decisions/0017-separate-bank-customer-authentication.md) is `Proposed`; team review is needed for separate customer/employee principals and JWT keys. Affects: students 1, 2 and 4.

## Bank card payment integration

- The Bank implements its PSP API and callback sender, but the PSP callback receiver and the mapping of bank `RESERVED` to the PSP's final payment status are not implemented/agreed. Agree the receiver URL, signature verification, idempotency on `eventId`, and status/error mapping before end-to-end integration. Affects: students 1 and 2.
- The bank dev Compose service forwards the eight required `CRYPTO_*` keys and separate JWT secrets, but does not set their values or `app.seed.*` properties; optional seed data therefore cannot be used from the documented stack as-is. Agree a safe local-only setup and test-data procedure without committing secrets. Affects: student 2.
- The bank accepts a `returnUrl` from the authenticated PSP request and checks URI syntax, but does not enforce an allowlist. Confirm that the PSP supplies it only from server-side merchant configuration and agree whether the bank also needs an allowlist. Affects: students 1 and 2.

## Bank account deposits

- The employee deposit API records a positive credit but does not receive or verify cash or an external transfer. Define the trusted source, evidence and reconciliation process before using it for real funds. Affects: student 2 and the team.

## MFA

- Account recovery when a user loses their authenticator device.
- PSP login currently has no TOTP, although [ADR 0014](decisions/0014-pci-dss-scope-per-system.md) puts MFA in scope for the PSP portal. Affects: student 1 and the team.

## PSP merchant onboarding

- The merchant overview still needs a contract for merchant profile and transaction history. Affects: student 1.

## Other

- No sequence diagram exists for parking extension, including payment confirmed after the session has already expired. The spec requires this rule to be justified with a sequence diagram. Affects: student 2.
- The editable `.drawio` source of the diagrams lives outside the repo. Commit it to `docs/diagrams/`.
- Account, IPS and authentication now use the customer pipeline; first password change and MFA enrollment stay on `/customer`. The native app has no mock mode or enrollment QR.
- Physical-device camera, SecureStore and reachable API/web URLs require device verification. Metro tunneling does not expose the bank API.
