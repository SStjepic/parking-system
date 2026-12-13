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

- Account, IPS and authentication now use the customer pipeline; first password change and MFA enrollment stay on `/customer`. The native app has no mock mode or enrollment QR.
- Physical-device camera, SecureStore and reachable API/web URLs require device verification. Metro tunneling does not expose the bank API.
