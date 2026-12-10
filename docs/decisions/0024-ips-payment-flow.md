# 0024: Reuse bank reservation lifecycle for correlated IPS PR payments

- **Status:** Superseded by [0025](0025-mobile-customer-authentication-integration.md)
- **Date:** 2026-12-07
- **Author:** student 4
- **Affects:** bank backend, bank payment page, bank mobile

## Context

Student 4 needs NBS IPS QR generation, mobile scanning and payment while preserving the existing card flow. The user approved a shared reservation/outbox lifecycle and deferred login/MFA/token issuance to the authentication owner.

## Decision

- Accept `QR` in the existing signed PSP initialization. Store one exact NBS PR payload and a unique random RO reference with the bank transaction. Use its locked converted RSD amount.
- Generate QR images using ZXing core 3.5.3 (UTF-8, error correction L). This dependency replaces non-trivial QR encoding; JDK ImageIO writes PNG without an additional image library.
- Validate locally for early feedback, then repeat validation and exact stored-payload comparison in the bank. QR data never determines the payer.
- Require `CUSTOMER` and an email principal for mobile endpoints. No auth implementation or bypass is added. Select the first RSD account sorted by account number.
- Lock the bank transaction, reserve atomically and enqueue the existing callback in one transaction. A unique customer/request key and transaction claim prevent duplicate reservation.
- Keep screen/service contracts. One environment URL selects HTTP account/payment services; mock authentication remains until its owner supplies the real adapter. Default local mode stays usable.

## Alternatives considered

- Separate IPS transaction/status/outbox tables: duplicates the working bank lifecycle and complicates reversal.
- Arbitrary QR transfers: outside the purchase flow and cannot safely correlate a PSP purchase.
- Unprotected endpoints or mock bearer acceptance: exposes real balances and funds before customer auth exists.

## Consequences

Cards and IPS share PSP status/reversal behavior. Live mobile integration depends on real authentication and reachable HTTPS; an Expo tunnel only exposes Metro. The implemented profile is PR, with positive, immutable purchase amounts; PT/PK/EK and real NBS settlement are outside scope.
