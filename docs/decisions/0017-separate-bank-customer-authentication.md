# 0017: Separate customer and employee authentication in the Bank

- **Status:** Proposed
- **Date:** 2026-12-08
- **Author:** student 2
- **Affects:** Bank customer API and employee API

## Context

The Bank serves employees who administer accounts and customers who may read only their own profile, accounts and masked cards. Reusing an employee principal, role claim or token parser for customers would couple distinct identity lifecycles and increase the risk of authorization confusion or cross-customer access.

## Decision

- Keep separate customer and employee principals, token services, authentication filters and route namespaces.
- Sign customer JWTs with a dedicated key and issuer; customer tokens carry customer-only phases and are rejected by employee routes, and employee tokens are rejected by customer routes.
- Share only password-policy/hash and TOTP primitives where their behavior is identical. Encrypt each customer's TOTP secret with a customer-specific encryption purpose and the immutable customer UUID as context.
- Derive the customer identity exclusively from the authenticated principal. Customer repositories must scope reads by that UUID; request-supplied IDs may select a resource only after its ownership is checked.
- Keep customer authentication API-only in this scope; the mobile or web client is separate work.

## Alternatives considered

- One actor-aware principal and shared token filter: rejected because it combines unrelated identity states and makes role/actor mistakes easier.
- Trust customer or account IDs in request bodies without repository ownership checks: rejected because it permits IDOR.
- Reuse the employee JWT signing key: rejected because a key compromise or configuration error would cross the identity boundary.

## Consequences

- Bank runtime configuration needs a distinct `CUSTOMER_JWT_SECRET` and `CRYPTO_CUSTOMER_TOTP_ENCRYPTION_KEY` in addition to the employee and existing card/PII keys.
- Customer sessions remain revocable through database-backed active state and password-change markers; full tokens are short-lived.
- MFA recovery and the customer-facing UI remain outside this decision and need separate design.