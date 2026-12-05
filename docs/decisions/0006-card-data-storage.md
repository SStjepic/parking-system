# 0006: Card data storage

- **Status:** Accepted
- **Date:** 2026-11-29
- **Author:** team
- **Affects:** bank (and, as a constraint, the PSP and parking system)

## Context

PCI DSS requirement 3 (protect stored account data) forbids storing sensitive authentication data after authorization and requires the PAN to be unreadable wherever it is stored.

## Decision

- Card data is entered only on the bank's payment page. The parking system and the PSP never receive or store a PAN, CVV or expiry date.
- The bank stores the PAN encrypted (`panCiphertext`), plus a hash (`panHash`) for lookup, plus `last4` for display.
- The CVV is never stored or logged anywhere.
- One payment URL (`BankTransaction`) is bound to one transaction. It has a time limit (`expiresAt`) and allows a single attempt (`used`).

## Alternatives considered

- Tokenizing at the PSP: this puts the PSP in PCI scope for card data without adding any value here.

## Consequences

Encryption key management for `panCiphertext` must be decided (see `security/pci-dss.md`). Logs and error messages of the bank's payment endpoints must be checked so they never contain card data.
