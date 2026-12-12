# 0023: Bank mobile targets iOS and Android only

- **Status:** Accepted
- **Date:** 2026-12-01
- **Author:** student 4
- **Affects:** bank mobile; supersedes the web-preview portions of ADR 0015

## Context

The user confirmed that the mobile app needs only iOS and Android and requested removing unnecessary template files and platforms.

## Decision

- Set Expo `platforms` to `ios` and `android`. Remove the web command, web configuration, favicon, camera fallback and memory-based web token storage.
- Delete `example/`, the archived original Expo template created by `reset-project`. It is not part of the active application.
- Remove unused direct template dependencies. Retain dependencies required by Expo Router and the native screens; framework transitive dependencies are managed by npm.
- Keep native icons/splash assets, tests, tooling and the license. Do not generate or commit native project directories while using Expo Go.
- Export both configured platforms with `npm run build`. Verify camera and session persistence on devices.

## Consequences

Browser preview is no longer supported. Screens and services remain shared between iOS and Android. Generated directories (`.expo`, `.test-build`, `dist`, `node_modules`) stay ignored and are recreated by their tools.
