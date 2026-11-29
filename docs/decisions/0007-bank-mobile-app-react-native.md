# 0007: Bank mobile app uses React Native

- **Status:** Accepted
- **Date:** 2026-11-29
- **Author:** team
- **Affects:** bank (mobile app), QR code payment

## Context

The spec requires a mobile app for the buyer's bank. Different customers can log in, scan an IPS QR code and pay it from the logged-in customer's account.

## Decision

The mobile app is built with React Native. It talks only to the bank backend's `/api`, following the same rules as the bank web frontend.

## Alternatives considered

- Native Android/iOS: two codebases and a different stack from the rest of the team's React frontends.

## Consequences

The project isn't created yet. Its location, tooling and how it reaches the bank backend from a device or emulator are still open (see [open questions](../open-questions.md)). Its commands must be added to `AGENTS.md` once it exists.
