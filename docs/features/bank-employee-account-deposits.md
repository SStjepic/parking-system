# Employee-recorded account deposits

- **Owner:** student 2
- **Systems:** Bank backend and employee web portal
- **Status:** Implemented; awaiting review
- **Spec:** Employee-authorized posting of deposits to customer accounts

## Scope

In:

- Positive account credits initiated by full-token employees or administrators.
- A required reason/reference, fresh one-use TOTP step-up, UUID idempotency key and audit event.
- Atomic account-balance update and an application-append-only account-deposit record with employee, account, amount, currency, before/after balances and timestamp.
- A modal in the employee customer directory that refreshes balances after a successful deposit.

Out:

- Withdrawals, balance corrections, direct balance editing, transfers initiated by customers, cash-desk hardware, and verification of actual cash or external bank-transfer receipt.

## Flow

1. A full-token employee searches the customer directory and selects an account.
2. The employee enters a positive amount, the account currency, a reason/reference and a fresh TOTP code.
3. The Bank checks account/currency compatibility, currency precision, employee status and the one-use TOTP step.
4. In one database transaction, the Bank locks the account, increments ledger balance, inserts the deposit posting and writes the audit event.
5. The frontend displays the posting result and reloads the directory. Available balance remains ledger balance minus reserved balance.

## Rules and validation

- The account ID comes from the employee-selected path, and the backend verifies the account exists; no client-supplied balance is accepted.
- Only a positive `CREDIT` is supported. Currency must be a supported ISO 4217 code matching the account, and the amount cannot exceed its fraction precision.
- A posting records the employee ID, account, positive amount, currency, description, before/after balance and `Instant` timestamp. The application does not update or delete postings; the account update, posting and audit event are atomic.
- PostgreSQL grants the Bank runtime role `INSERT`/`SELECT` but not `UPDATE`/`DELETE` on `account_deposit`; a database trigger also rejects mutation attempts. Audit rows use the same database protection.
- The account row is pessimistically locked while the balance is calculated and updated, preventing lost credits from concurrent deposits.
- A unique idempotency UUID makes identical retries by the same employee return the original result. Reusing the key for another employee, account or payload returns `409`.
- `reservedBalance` is untouched; `availableBalance` remains `balance - reservedBalance`.
- The response uses `Cache-Control: no-store` and contains no customer identity data or card data.
- The operation records an employee-entered deposit after funds have been verified through the applicable bank process; it does not itself verify or receive funds. Agree that process before any real-money deployment.

## How to try it locally

Start the Bank profile and sign in at `/employee` with a full-MFA employee account. Open the customer directory, select **Uplati na račun**, and enter a positive amount, a short reason/reference and a fresh authenticator code. Use only a synthetic local account; the API does not verify actual funds.

## Tests

Run the focused endpoint-flow tests:

```powershell
docker compose run --rm --no-deps bank-backend mvn -B -Dtest=AccountDepositFlowTest test
```

Run the complete Bank backend tests and employee frontend checks:

```powershell
docker compose run --rm --no-deps bank-backend mvn -B test
npm --prefix 'bank\frontend' test
npm --prefix 'bank\frontend' run lint
npm --prefix 'bank\frontend' run build
```

`AccountDepositFlowTest` covers positive deposits, currency and precision validation, authorization, fresh/replayed TOTP, idempotent retries, audit, and concurrent updates. `employeeApi.test.js` verifies the frontend request, step-up and idempotency headers, and no-store behavior.