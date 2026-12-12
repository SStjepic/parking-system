# 0022: Bank mobile uses centralized English content

- **Status:** Superseded by [0026](0026-serbian-mobile-content-and-development-data.md); local mock behavior superseded by [0025](0025-mobile-customer-authentication-integration.md)
- **Date:** 2026-12-01
- **Author:** student 4
- **Affects:** bank mobile presentation; supersedes the visible demo-label rule in ADR 0015

## Context

The user requested English-only screens, editable text in one place and removal of visible demo labels while retaining transaction-check buttons. The course specification and existing team decisions do not prescribe the name "SEP Banka".

## Decision

- Store user-facing text in `bank/mobile/src/content/en.json`: screen titles, instructions, buttons, validation/service errors, fixture display data, application name and camera permission text.
- Use the neutral application name `Bank`. `app.config.js` reads the name and permission text from the same JSON as the screens.
- Remove demo banners, credentials, fixed-code hints and implementation explanations from screens. Keep success, insufficient-funds and delayed-confirmation shortcuts.
- Keep the local mock service behavior and credentials unchanged. Technical documentation continues to describe its limitations.

## Alternatives considered

- A localization framework: unnecessary for one requested language.
- Separate strings in app configuration and UI: application names would diverge again.

## Consequences

Edit `en.json` to change presentation text. App name and native permission metadata require an Expo restart and, for standalone apps, a rebuild. Removing labels does not implement bank integration, TOTP or IPS validation.
