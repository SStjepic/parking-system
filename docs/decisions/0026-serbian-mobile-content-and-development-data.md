# 0026: Use static Serbian mobile content and normal development database initialization

- **Status:** Accepted
- **Date:** 2026-12-10
- **Author:** student 4
- **Affects:** Bank mobile content and development documentation

## Context

The customer requested matching the Serbian bank web portal, retaining English content, and removing special SQL for legacy local database upgrades. Customer authentication and shared IPS payment behavior remain as defined in ADR0025.

## Decision

Import `src/content/sr.json` for native UI, service errors and app/camera metadata. Retain `en.json` with the same keys. No runtime language selection or localization framework is added.

Remove the legacy Flyway-history reconciliation helper and its instructions. Normal schema migrations, including IPS V14, remain. Disposable local databases can be recreated and seeded normally; preserve data needed by teammates separately. Existing databases do not need to be deleted just to apply content changes. Exchange-rate code and configuration remain unchanged.

## Consequences

Content is edited in Serbian by default; changing the static import selects English. Initial password/MFA setup remains in the customer web portal. The manual test guide covers reachable phone URLs and signed QR initialization using the existing development helper.
