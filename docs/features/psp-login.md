# PSP dashboard login

- **Owner:** student 1
- **Systems:** Payment Service Provider frontend and backend
- **Status:** Done
- **Spec:** PSP client and admin portal

## Scope

Implements login and logout for pre-provisioned PSP users. Public registration,
password changes, client provisioning, and role-specific dashboard features are
not included.

## Flow

1. The browser requests a CSRF token.
2. The user submits email, password, and a six-digit authenticator code.
3. The backend verifies the BCrypt password and TOTP, then creates a server-side
   session and returns the user identity and role.
4. The frontend restores the session through `/api/auth/me`; logout invalidates it.

## Rules and validation

- Email is normalized to lowercase.
- Bootstrap passwords must be 12–72 UTF-8 bytes and contain letters and digits.
- Login failures return the same response for unknown users, wrong passwords,
  invalid TOTP codes, and locked accounts.
- Ten failed attempts lock an account for 30 minutes. Accepted TOTP time steps
  cannot be reused.
- Roles are `SUPER_ADMIN` and `CLIENT`; authorization remains deny-by-default.

## Security

- BCrypt password hashes; TOTP secrets are encrypted with AES-GCM in the PSP DB.
- TOTP uses six digits, a 30-second period, SHA-1, and accepts one adjacent time
  step for clock drift.
- Sessions are stored in the PSP database, expire after 15 minutes idle, use
  `HttpOnly`/`SameSite=Lax` cookies, rotate the session ID at login, and require
  CSRF tokens for state-changing requests.
- Login successes, failures, account lockouts, and logouts are audited with the
  account (when known), remote address, and timestamp.
- The bootstrap password and TOTP secret are not logged or returned by the API.

## Configuration

Set all four variables before starting the PSP for the first time:

- `PSP_BOOTSTRAP_ADMIN_EMAIL`
- `PSP_BOOTSTRAP_ADMIN_PASSWORD`
- `PSP_BOOTSTRAP_ADMIN_TOTP_SECRET` (Base32, at least 160 bits)
- `PSP_MFA_ENCRYPTION_KEY` (Base64 encoding of a random 32-byte key)

The bootstrap user is created once as `SUPER_ADMIN`. Existing users are not
overwritten on restart. If the email, password, and TOTP variables are all
empty, the service starts without creating an account; partial account
configuration fails startup. Keep these values in the environment or a secret
manager, never in source control.

Add the Base32 TOTP secret to an authenticator app using six digits, SHA-1, and a
30-second period. The encryption key must remain stable while stored TOTP
secrets are in use.

## How to try it locally

Set the four bootstrap variables in the shell, then run:

```sh
docker compose --profile payment-processor up --build --wait
```

Open http://localhost:5173 and log in with the configured email, password, and
current authenticator code. No registration page or endpoint is provided.

## Tests

- `auth/AuthControllerTests`: CSRF, successful login, session fixation, TOTP
  replay rejection, generic login failures, lockout, logout, and absent
  registration.
- `auth/TotpServiceTests`: RFC 6238 SHA-1 vectors.
- `user/PspAdminBootstrapTests`: one-time environment bootstrap, BCrypt, and
  encrypted TOTP secret.
- `WebSetupTests`: anonymous access is denied by default.
