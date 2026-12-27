# PSP merchant onboarding

- **Owner:** student 1
- **Systems:** Payment Service Provider frontend and backend
- **Status:** Partial
- **Spec:** PSP client and admin portal

## Scope

Creates a merchant record and a `MERCHANT` PSP user from the super-admin form.
The account receives a generated temporary password by asynchronous email. The
frontend includes a mandatory password-change screen and an initial merchant
overview. The backend enforces the temporary-password change and its expiry;
merchant payment APIs and dashboard data remain backend work.

## Flow

1. A logged-in `SUPER_ADMIN` opens the merchant administration page.
2. The admin submits the merchant name, tax ID (PIB) and contact email to
   `POST /api/admin/merchants`.
3. The PSP normalizes the contact email and creates the merchant, user, encrypted
   email-outbox row, and audit event in one database transaction.
4. The PSP returns `201` with the merchant ID, name, contact email, status, and
   creation time; it never returns the password.
5. A scheduled worker leases due rows, sends invitation email outside the
   transaction, then marks each row sent or schedules a retry.
6. On first login, the response and `/api/auth/me` expose
   `mustChangePassword: true`, and the session is restricted to profile, password
   change, logout, and CSRF bootstrap until the password is changed.
7. `POST /api/auth/password` verifies the current temporary password, stores a
   BCrypt hash for the new password, clears the expiry, and audits the change.

## Rules and validation

- Only `SUPER_ADMIN` may call the admin endpoint. `MERCHANT` users receive 403.
- Merchant name is required, trimmed, and limited to 150 characters.
- Contact email is required, must have a valid email format, and is limited to
  254 characters; it is normalized to lowercase and must be unique across
  merchants and PSP users. Conflicts return 409.
- Tax ID (PIB) is required and must be exactly 9 digits. It is sent to the bank
  as `sellerTaxId` with every bank payment.
- Temporary passwords are generated with 16 characters, hashed with BCrypt for
  login, and expire after 72 hours.
- Expired temporary passwords cannot create a session or be changed. New
  passwords must be 12–72 UTF-8 bytes, include a letter and a number, and differ
  from the current password.
- Outbox delivery retries after 30 seconds with exponential backoff capped at an
  hour, up to 8 attempts. Terminal failures clear the encrypted password.
- Delivery is at-least-once; an SMTP success followed by a database failure can
  send the same invitation again.
- Existing `MERCHANT` users are backfilled to merchant records during migration;
  where no historical business name exists, their email is used as the display
  name and the earliest `SUPER_ADMIN` is recorded as creator.

## Security

- State-changing requests use the existing session and CSRF protection.
- The endpoint is restricted by role in `config/SecurityConfig.java`.
- Successful creation records actor, action, merchant resource ID, IP address,
  and timestamp; passwords and email contents are not audited or logged.
- Password changes are recorded with actor, action, IP address, and timestamp;
  password values are never included in the audit record.
- The temporary password is encrypted in the outbox with AES-256-GCM and erased
  after delivery or terminal failure. The stable 32-byte key comes from
  `PSP_OUTBOX_KEY`; key rotation is not implemented.
- PSP access control and password authentication are in the scope of proposed
  [ADR 0014](../decisions/0014-pci-dss-scope-per-system.md). PSP storage of this
  non-card secret is hardening, not a PCI DSS Requirement 3 control.
- The merchant overview is an empty-state UI only: no merchant transaction,
  profile, or integration-management endpoint is currently defined. It does not
  display fabricated payment data or secret integration credentials.

## How to try it locally

Generate a random key with `openssl rand -base64 32`, set it as `PSP_OUTBOX_KEY`,
and start the payment processor profile:

```sh
docker compose --profile payment-processor up --build --wait
```

Copy `.env.example` to `.env` and set `PSP_SMTP_USERNAME` to the Gmail sender
address and `PSP_SMTP_PASSWORD` to its Google App Password. Gmail uses
`smtp.gmail.com:587` with SMTP authentication and STARTTLS. Keep `PSP_OUTBOX_KEY`
stable across restarts; never commit it or the `.env` file. SMTP is not part of
the backend health check; delivery failures are retried by the outbox worker.

Sign in as a PSP `SUPER_ADMIN` and submit a merchant name, PIB and email at
http://localhost:5173. Check the recipient mailbox for the invitation email.

## Tests

- `admin/AdminMerchantControllerTests`: persisted creation, password hashing,
  encrypted outbox data, expiry, retry/sent lifecycle, audit, duplicate emails,
  role denial, and validation errors.
- `email/MerchantEmailWorkerTests`, `MerchantEmailSenderTests`,
  `MerchantEmailStateTests`, `MerchantEmailClaimConcurrencyTests`, `SecretCipherTests` and
  `merchant/TempPasswordGeneratorTests`: worker outcomes, retry/state rules,
  concurrent claims, AES-GCM integrity, and generated password constraints.
- `auth/AuthControllerTests`: login expiry, forced password change, session
  restrictions, password validation, and audit behavior.
- Frontend: run `npm run lint` and `npm run build` in `payment_processor/frontend`.