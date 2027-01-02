# 0004: Payment methods are plugin services

- **Status:** Superseded by 0033
- **Date:** 2026-11-29
- **Author:** team
- **Affects:** PSP, payment plugins

## Context

The spec requires the PSP to be pluggable (new methods such as Payoneer or other cryptocurrencies with minimal effort) and to add methods without downtime.

## Decision

- Each payment method (bank card/QR, PayPal, crypto) is a separate service with its own database (`BankPayment`, `PayPalPayment`, `CryptoPayment`).
- The PSP core knows methods only as `PaymentMethod` rows that clients subscribe to. A plugin row links to the core through `PaymentAttempt.attemptId`.
- Adding a method means deploying a new plugin and inserting a `PaymentMethod` row, without changing PSP core code.

## Alternatives considered

- Methods as modules inside the PSP: simpler, but adding one requires redeploying the PSP and couples the code paths of all methods.

## Consequences

The PSP ↔ plugin API must be uniform across methods and documented in `docs/api/`. The plugins aren't in the Compose stack yet.
