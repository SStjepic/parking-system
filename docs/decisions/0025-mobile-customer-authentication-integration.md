# 0025: Integrate native IPS payments with the customer authentication pipeline

- **Status:** Accepted; development database upgrade policy superseded by [0026](0026-serbian-mobile-content-and-development-data.md)
- **Date:** 2026-12-10
- **Author:** student 4
- **Affects:** Bank backend, mobile app, development seed

## Context

Customer authentication now exists with dedicated JWT keys, UUID principals and phased login. The native scaffold previously assumed an email principal and local mock sessions.

## Decision

Use existing customer login, TOTP verification, profile and accounts. Require `CUSTOMER_FULL` for `/api/customer/ips/**` and derive all ownership from `CustomerPrincipal.id()`. Preserve shared reservation, reversal, audit and outbox behavior.

The employee provisions customers. Initial password change and MFA enrollment happen on `/customer`; mobile redirects incomplete customers there. Native never requests or stores enrollment secrets. Phase tokens stay in memory; only full-token metadata is stored in SecureStore. Logout is local because the backend has no logout endpoint.

Remove runtime mocks. Configure reachable native API and web origins. Preserve all existing data and keys; development seeding creates only missing fixtures and does not rotate existing credentials or reset balances/MFA. Exchange rates remain unchanged.

## Alternatives considered

- Add support for email/role-based mobile authentication: rejected because it duplicates the customer pipeline.
- Keep mock authentication with real payments: rejected because mock tokens cannot represent real bank customers.

## Consequences

First login requires the web customer portal. The native app requires the bank backend. Legacy IPS V5 databases need the documented checked migration-history reconciliation before upgrade.
