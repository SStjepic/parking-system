# Bank employee administration

- **Owner:** student 2
- **Systems:** Bank backend and employee web client
- **Status:** Done
- **Spec:** Bank staff authentication and administration; PCI DSS requirements 7, 8 and 10 (see [scope ADR 0014](../decisions/0014-pci-dss-scope-per-system.md))

## Scope

In:

- Admin-only employee directory, creation, activation/deactivation, password reset and MFA reset.
- Employee registration requires the same personal, address, contact and identity-document fields as personal-customer onboarding.
- Single-use temporary passwords, returned only by the create/reset response.
- TOTP step-up before every employee lifecycle mutation.

Out:

- Business-customer onboarding and account/card issuance are covered by separate feature docs; the employee web client is documented in [Bank employee web portal](bank-employee-web.md).
- Admin creation or lifecycle management of another administrator; the API only manages `EMPLOYEE` accounts.

## Flow

1. An administrator signs in using the existing employee password/MFA flow and obtains a `FULL_ADMIN` token.
2. The admin reads `GET /api/admin/employees`, or submits an employee mutation with the current TOTP code in `X-Step-Up-Code`.
3. The bank accepts only a valid TOTP step newer than the employee's last accepted step. Successful changes are audited; failed/replayed codes are audited and use the existing MFA lockout.
4. Create and password-reset responses return a temporary password with `Cache-Control: no-store`; the employee must change it at first sign-in.
5. Admins can use the employee web portal to perform these operations; backend role checks and fresh step-up validation remain authoritative.

## Rules and validation

- Admin routes require `FULL_ADMIN`; all other routes remain denied by default.
- Employee first/last name, JMBG, date of birth, nationality, address, email, phone and identity-document fields are required and validated; email is normalized to lowercase and email/JMBG must be unique.
- Employee JMBG and identity-document number are encrypted at rest with the employee UUID as context; JMBG uniqueness uses a keyed digest with an employee-specific domain prefix. Neither value appears in employee directory responses or audit events.
- Admin mutations target employee accounts only. Disabling, re-enabling, password reset and MFA reset invalidate existing employee sessions.
- Temporary passwords use the existing secure generator and password policy. Password hashes, TOTP secrets and temporary passwords are not included in directory responses or audit events.
- Status requests that do not change the current status are idempotent and do not emit another status-change audit event.

## Edge cases and special cases

| Case | Handling |
| --- | --- |
| Missing, invalid or replayed step-up code | Return 403, record `EMPLOYEE_STEP_UP_FAILED`; a replay cannot authorize a second mutation. |
| Repeated employee email | Return 409; no employee is created. |
| Target does not exist or is an administrator | Return 404; administrator accounts cannot be disabled or reset through this API. |
| Employee disabled or reactivated | Existing tokens are rejected; changing the password marker also prevents old tokens from becoming valid after reactivation. |
| Password reset | Return a new random temporary password once, force password change, clear login lockout and invalidate sessions. |
| MFA reset | Clear the encrypted TOTP secret and replay marker, reset MFA failures and invalidate sessions; next sign-in must enroll MFA again. |

## Security

- The employee authentication filter loads the current role and status from the database; `/api/admin/**` requires `FULL_ADMIN`.
- Mutations require a one-use TOTP step. Step-up attempts use existing lockout counters; audit records contain actor, action and employee ID, never the TOTP code or generated password.
- Temporary-password responses use `no-store`; employee directory responses never include password hashes or TOTP material.
- The employee password/MFA and admin actions contribute to PCI DSS 8 and 10 controls for the Bank, as scoped by ADR 0014. Control status is tracked in [pci-dss.md](../security/pci-dss.md).

## Configuration

No additional configuration is required. Existing `app.employee.max-failed-attempts`, `app.employee.lock-minutes`, password policy, JWT and TOTP encryption settings apply.

## How to try it locally

Use the existing test administrator's `FULL_ADMIN` token and a current TOTP code in `X-Step-Up-Code` for write requests. Do not put real passwords, TOTP codes or secrets in source control or logs.

```sh
docker compose run --rm --no-deps bank-backend mvn -B -Dtest=AdminEmployeeFlowTest test
```

The test fixtures create an enrolled administrator and exercise the API through MockMvc; no live service or external system is called.

## Tests

- `employee/controller/AdminEmployeeFlowTest`: admin authorization, employee KYC validation/encryption, unique JMBG, creation/listing, one-time password delivery, step-up replay rejection, status changes, session invalidation, password/MFA resets, audit and `no-store`.
- `crypto/EmployeePiiServiceTest`: employee identity encryption context and domain-separated JMBG digest.
- `employee/controller/EmployeeMfaFlowTest` and `employee/service/EmployeeMfaServiceTest`: employee enrollment/login MFA and TOTP replay/lockout behavior.
- Customer login/MFA is a separate API feature; no automated browser end-to-end test is configured for the employee UI.