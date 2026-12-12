# PSP dashboard login

- **Owner:** student 1
- **Systems:** Payment Service Provider frontend and backend
- **Status:** Partial
- **Spec:** PSP client and admin portal

## Scope

Implements email/password login and logout for pre-provisioned PSP users. A
merchant with a temporary password must change it before accessing other
authenticated endpoints. The frontend provides the password-change screen and
an initial merchant overview; MFA and merchant payment-data APIs are not
implemented. Admin merchant provisioning and temporary credentials are
documented in [PSP merchant onboarding](psp-merchant-onboarding.md).

## Flow

1. The browser requests a CSRF token.
2. The user submits email and password.
3. The backend verifies the BCrypt password, then creates a server-side session
   and returns the user identity, role, and `mustChangePassword` state.
4. An unexpired merchant temporary password sets `mustChangePassword`; the
   session can access `/api/auth/me`, `POST /api/auth/password`, logout, and the
   public CSRF bootstrap endpoint.
5. Password change verifies the current password, stores a BCrypt hash, clears
   the temporary expiry, records an audit event, and updates the current session.
6. The frontend restores the session through `/api/auth/me`; logout invalidates it.

## Rules and validation

- Email is normalized to lowercase.
- Bootstrap passwords must be 12–72 UTF-8 bytes and contain letters and digits.
- Login failures return the same response for unknown users, wrong passwords,
  and locked accounts.
- Ten failed attempts lock an account for 30 minutes.
- Roles are `SUPER_ADMIN` and `MERCHANT`; authorization remains deny-by-default.
- Temporary merchant credentials set `mustChangePassword` and expire after 72
  hours. Expired credentials cannot create a session or change the password.
- `POST /api/auth/password` accepts `{ "currentPassword": "...", "newPassword": "..." }`;
  the new password must be 12–72 UTF-8 bytes and contain a letter and a number.
- Login and `/api/auth/me` responses include `mustChangePassword`; it becomes
  `false` after the password change succeeds.

## Security

- Passwords are stored as BCrypt hashes. PSP MFA is not implemented yet.
- Sessions are stored in the PSP database, expire after 15 minutes idle, use
  `HttpOnly`/`SameSite=Lax` cookies, rotate the session ID at login, and require
  CSRF tokens for state-changing requests.
- Login successes, failures, account lockouts, and logouts are audited with the
  account (when known), remote address, and timestamp.
- Password changes are audited with the actor, remote address, and timestamp;
  passwords are never included in audit data.
- Bootstrap and merchant passwords are not logged or returned by the API.

## Configuration

The bootstrap administrator email and password default to development values in
`application.properties`; override them together before starting the PSP:

- `PSP_BOOTSTRAP_ADMIN_EMAIL`
- `PSP_BOOTSTRAP_ADMIN_PASSWORD`

The bootstrap user is created once as `SUPER_ADMIN`; existing users are not
overwritten on restart. If both variables are empty, startup skips account
creation; setting only one fails startup. Keep overrides in the environment or
a secret manager, never in source control. The development defaults are not for
deployment.

## How to try it locally

Set bootstrap overrides if needed and configure `PSP_OUTBOX_KEY` as described in
[PSP merchant onboarding](psp-merchant-onboarding.md), then run:

```sh
docker compose --profile payment-processor up --build --wait
```

Open http://localhost:5173 and log in with the bootstrap email and password. No
registration page or endpoint is provided.

## Tests

- `auth/AuthControllerTests`: CSRF, successful login, session fixation, generic
  login failures, lockout, logout, forced password change, expiry, authorization,
  password validation, and absent registration.
- `user/PspAdminBootstrapTests`: one-time environment bootstrap and BCrypt hash.
- `WebSetupTests`: anonymous access is denied by default.
