# 0015: Authenticate PSP–Bank calls with timestamped HMAC

- **Status:** Proposed
- **Date:** 2026-12-05
- **Author:** student 2
- **Affects:** Bank, PSP; card payment and status callbacks

## Context

The PSP calls the bank to initialize payments, query status and request reversals. The bank also sends asynchronous payment outcomes to the PSP. Both directions need PSP-scoped authentication, request integrity and freshness without coupling the systems' databases or sharing internal IDs ([ADR 0001](0001-business-identifiers-between-systems.md)). The implemented Bank endpoints and callback sender use HMAC; the PSP-side integration still needs agreement and implementation.

## Decision

- Authenticate each PSP–Bank request with a per-PSP 32-byte HMAC-SHA256 key, identified by that PSP's bank-issued `pspMerchantId`.
- Send `X-Merchant-Id`, `X-Timestamp` (Unix epoch seconds) and `X-Signature` (lowercase hex). Sign `timestamp + "\n" + HTTP method + "\n" + raw path and query + "\n" + exact request body bytes`; use an empty body for GET.
- Reject stale timestamps (Bank default tolerance: 300 seconds), invalid signatures and inactive merchants. Compare signatures in constant time.
- Sign Bank→PSP callbacks with the same PSP key and canonical request format. Use a unique `eventId` for idempotent callback processing.
- Encrypt the bank's stored merchant HMAC key at rest. HMAC is application authentication and integrity only; TLS remains required for transport confidentiality and peer authentication.

## Alternatives considered

- **API key in a request header only:** does not bind credentials to the request body or target and does not provide freshness.
- **Mutual TLS only:** provides transport-level peer authentication, but does not give the application-level signed event format used by the existing callback/outbox flow.
- **HMAC without a timestamp:** permits replay of captured requests.

## Consequences

- Both systems must agree on byte-exact canonicalization, timestamp tolerance, key provisioning and rotation before production integration. Status-changing requests must remain idempotent so a fresh-signature retry is safe.
- A request replayed inside the timestamp window is not blocked by a nonce cache; safety relies on init idempotency, idempotent reversal and read-only status lookup.
- The bank implementation's unique merchant/STAN/timestamp key makes repeated initialization safe; callback consumers must deduplicate `eventId`.
- HMAC does not encrypt PAN or other request contents in transit. HTTPS/TLS and safe key provisioning remain required; the bank's dev Compose profile currently lacks its required crypto-key and seed configuration.
- The related HTTP contracts are [PSP → Bank](../api/psp-bank.md) and [Bank → PSP](../api/bank-psp.md).