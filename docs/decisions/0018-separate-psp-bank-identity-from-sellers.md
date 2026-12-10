# 0018: Separate PSP bank identity from business sellers

- **Status:** Accepted
- **Date:** 2026-12-08
- **Author:** student 2
- **Affects:** Bank, PSP; business onboarding and Bank card payments

## Context

The Bank needs a distinct customer record for each business receiving payments and for the PSP providing payment processing. Previously, a Bank `Merchant` combined the PSP's API credentials with a seller's account, preventing one PSP identity from representing multiple sellers.

## Decision

- Register the PSP and each seller as separate `BUSINESS` Bank customers, each with its own RSD account.
- A Bank `Merchant` is the PSP's Bank API identity, linked to the PSP customer. A PSP has one `pspMerchantId`, HMAC key and callback URL.
- The PSP sends the seller's `sellerTaxId` with each payment. The Bank resolves it to a registered business and its RSD account; the same PSP credentials may be used for any registered business.
- Do not maintain a PSP-to-seller allowlist under this policy. The Bank still rejects an invalid or unknown PIB, a non-business customer, and a business without an RSD account.

## Alternatives considered

- **Credentials attached to each seller:** prevents one PSP identity from serving multiple businesses and requires separate secrets per seller.
- **Explicit PSP-to-seller approval links:** limits each PSP to approved sellers, but was not selected for this iteration.

## Consequences

- The Bank database must link each `Merchant` to the PSP customer, not to the seller account; existing records are migrated through their former account owner.
- A PSP's HMAC identity scopes payment transactions and callbacks to that PSP, while seller accounts are selected independently using `sellerTaxId`.
- The chosen global scope is broad: any registered PSP can initiate a payment for any registered business. If that is not acceptable operationally, introduce explicit PSP-to-seller authorization before enabling multiple PSPs in production.