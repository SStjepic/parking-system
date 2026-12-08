# 0016: Protect customer identity numbers at rest

- **Status:** Proposed
- **Date:** 2026-12-08
- **Author:** student 2
- **Affects:** Bank personal account opening and customer identity data

## Context

Opening a personal account now requires JMBG and an identity-document number. Both are high-risk identifiers that must support later bank operations without being stored as readable database values. JMBG must also be unique across customer records, while randomized authenticated encryption cannot support a direct unique constraint.

## Decision

- Encrypt JMBG and identity-document number with AES-GCM under a dedicated customer-PII encryption key, binding ciphertext to the customer UUID and a field-specific encryption purpose.
- Store a keyed HMAC-SHA256 of JMBG under a separate key and enforce uniqueness on that digest.
- Do not return either identifier from account-opening responses or include it in audit events or request DTO string representations.
- Keep the new database columns nullable for legacy and seeded customers; the employee account-opening API requires and validates the complete set of personal-account details.

## Alternatives considered

- Store JMBG and document numbers in plaintext: rejected because database access would expose reusable identity numbers.
- Store only a one-way hash: rejected because the bank cannot recover the identifiers for later authorized operations.
- Use randomized ciphertext for duplicate detection: rejected because encrypting the same JMBG produces different ciphertext and cannot enforce uniqueness.

## Consequences

- Runtime configuration requires distinct `CRYPTO_CUSTOMER_PII_ENCRYPTION_KEY` and `CRYPTO_CUSTOMER_PII_HASH_KEY` values, each containing a 32-byte Base64 key.
- Key rotation and re-encryption of existing identity ciphertexts require a future operational procedure.
- Other personal profile fields remain regular bank-customer columns; any future read API must apply customer/employee authorization and avoid exposing data unnecessarily.