# 0019: Record employee account deposits as credit postings

- **Status:** Proposed
- **Date:** 2026-12-10
- **Author:** student 2
- **Affects:** Bank account operations and employee web portal

## Context

Employees need a controlled way to record a customer-account deposit. Directly overwriting a balance provides no durable transaction history, while withdrawals and generic corrections are outside the requested scenario.

## Decision

- Support only positive employee-entered credit postings; do not expose debit, correction or direct-balance endpoints.
- Require a full employee or administrator token, a fresh one-use TOTP step-up, a matching account currency, a reason/reference and an idempotency UUID for a new posting.
- Persist the account, employee, amount, currency, reason, before/after balances and timestamp. The application does not update or delete postings; lock the account and commit the posting, balance change and audit event in one transaction.
- Return the original result for the same employee and payload when the idempotency key is repeated; reject the key if the request differs.
- The operation records a deposit after the bank has verified receipt of funds; it does not integrate with or validate a cash desk or external transfer.

## Alternatives considered

- **Directly set the account balance:** rejected because it can erase the previous amount and leaves no posting-level history.
- **Add debit and adjustment types now:** rejected because only the employee deposit scenario is in scope and each additional operation needs its own controls and tests.
- **Treat an API request as proof that funds were received:** rejected because this endpoint has no trusted cash-desk or transfer confirmation integration.

## Consequences

- A deposit table and unique idempotency key provide durable records and prevent repeated credits; account locking protects concurrent updates.
- A separate funding-source verification process is still required before using this flow for real funds; see [open questions](../open-questions.md#bank-account-deposits).