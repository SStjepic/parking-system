# 0031: Run the initial PayPal checkout inside the PSP

- **Status:** Proposed
- **Date:** 2027-01-01
- **Author:** student 1
- **Affects:** PSP, PayPal checkout, merchant payment methods

## Context

Accepted [ADR 0004](0004-payment-methods-as-plugins.md) says each payment method, including PayPal, is a separate service. The PayPal owner has requested a basic PayPal checkout in the current PSP, with each merchant's own PayPal REST app credentials. The separate plugin services do not yet exist.

## Decision

- Implement PayPal order creation, buyer return/cancellation, and capture in the PSP service for this release.
- Store PayPal order/capture state in the PSP database, separate from Bank payment records.
- Encrypt merchant PayPal client secrets and per-payment credential snapshots using a dedicated `PSP_PAYMENT_METHOD_CONFIG_KEY`.
- Convert the PSP transaction amount to USD using the Bank's public RSD conversion rates. Keep the original PSP amount/currency for merchant status and webhook reporting; persist the PayPal USD amount and both rates separately.
- Treat buyer cancellation as terminal `FAILED`. Do not implement PayPal refunds.

This is a proposed deviation from ADR 0004 and requires team agreement before it replaces that accepted decision.

## Alternatives considered

- Build the separate PayPal plugin service now: follows ADR 0004, but the plugin runtime and contract are not implemented.
- Capture in the PSP's Bank payment model: rejected because Bank and PayPal payment state have different provider references and lifecycles.

## Consequences

- The PSP calls PayPal directly using merchant-owned credentials and redirects the buyer through PayPal's Orders v2 API.
- PayPal capture confirmation is verified server-side against the stored order, transaction reference, USD amount, and currency. Browser redirects alone never establish success.
- The PayPal credential-encryption key must remain stable across restarts and be separate from `PSP_OUTBOX_KEY`.
- Crypto remains outside this implementation. The team must decide whether to keep PayPal in-process or move it to a plugin when ADR 0004 is reviewed.
- A capture that races with cancellation is recorded and logged, but the transaction remains `FAILED`; refunds and automated reconciliation are out of scope.
