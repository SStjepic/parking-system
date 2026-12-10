# Bank personal account opening and card issuance

- **Owner:** student 2
- **Systems:** Bank backend and employee web client
- **Status:** Done
- **Spec:** Bank employee operations; personal account opening and card issuing

Employee account opening and card issuance are implemented. Customer login/MFA and customer-facing account/card reads are implemented separately; see [Bank customer authentication](bank-customer-authentication.md).

## Scope

In:

- An authenticated employee opens an individual customer with required personal, address, contact and identity-document details, and an RSD account with a zero balance.
- The employee receives the generated temporary password once in the account-opening response.
- An employee issues a supported card for an individual RSD account and receives its card details once.

Out:

- Business customer/account onboarding (documented separately in [Bank business customer and PSP merchant onboarding](bank-business-and-psp-onboarding.md)), non-RSD personal accounts, customer-initiated account opening, and customer web/mobile UI.
- Re-reading or recovering PAN/CVV after the issuance response.

## Flow

1. A full employee or admin token calls `POST /api/employee/customers` with first/last name, JMBG, date of birth, nationality, address, email, phone number and identity-document details.
2. The bank validates and normalizes the input, rejects duplicate email/JMBG, creates an `INDIVIDUAL` customer and an RSD account with zero available and reserved balances, hashes a generated temporary password, and records `CUSTOMER_CREATED` and `ACCOUNT_OPENED` audit events.
3. The API returns customer/account identifiers and the temporary password with `Cache-Control: no-store`.
4. The employee calls `POST /api/employee/accounts/{accountId}/cards` with a UUID `Idempotency-Key` header and a supported card `brand`.
5. The bank validates account ownership type/currency, delegates issuance to `CardIssuingService`, persists encrypted PAN, PAN hash and last four digits, derives CVV without storing it, and records `CARD_ISSUED`.
6. The API returns PAN, expiry and CVV once with `Cache-Control: no-store`. Reusing the issuance key returns a conflict rather than the previous card data.

## Personal account request

All fields in this request are required. JMBG must be 13 digits with a valid check digit and its encoded date must match `dateOfBirth`; birth date must be in the past and document expiry must be in the future. Document type is `IDENTITY_CARD` or `PASSPORT`.

```json
{
  "firstName": "Mila",
  "lastName": "Milic",
  "jmbg": "0201990123450",
  "dateOfBirth": "1990-01-02",
  "nationality": "Serbian",
  "country": "Serbia",
  "city": "Novi Sad",
  "street": "Main Street",
  "streetNumber": "12A",
  "postalCode": "21000",
  "email": "mila@example.com",
  "phoneNumber": "+381641234567",
  "identificationDocumentType": "IDENTITY_CARD",
  "identificationDocumentNumber": "AB123456",
  "identificationDocumentExpiryDate": "2099-01-02"
}
```

## Rules and validation

- Both routes require a full employee or admin authority; other routes remain deny-by-default.
- First and last name, nationality, country, city, street, street number, postal code, email and phone number are required and have explicit size/format validation. Email is trimmed and lowercased; other text values are trimmed before storage. The stored `fullName` is composed from first and last name.
- JMBG is required, must contain 13 digits, pass its check digit and agree with the date of birth. Birth date must be in the past; document expiry must be in the future. The document type must be `IDENTITY_CARD` or `PASSPORT`; document number must be 1–32 allowed alphanumeric/separator characters.
- Duplicate email or JMBG returns `409 Conflict`. The temporary password is returned only once; the customer must change it at first login. No customer password-reset or recovery endpoint exists yet, so a lost response cannot be recovered through this API.
- Legacy and seeded customers may have null identity-detail columns; this endpoint requires the complete set for every newly opened personal account.
- Card requests require a non-null supported brand and a UUID `Idempotency-Key`. The key is unique in the database; a duplicate returns `409 Conflict`.
- Cards can only be issued to an existing individual RSD account. A missing account returns `404`; unsupported brands or ineligible accounts return `400`.
- Successful responses return `201 Created`. The full PAN/CVV is not available from later read operations.

## Edge cases and special cases

| Case | Handling |
| --- | --- |
| Invalid account-opening input or unauthenticated request | Rejected before customer/account creation (`400` or `401`). |
| Duplicate email | Conflict; no second customer or account is created. |
| Card request without an idempotency key or with an unsupported brand | Rejected; no card is created. |
| Unknown account ID | `404`; no card is created. |
| Business or non-RSD account | Card issuance is rejected. |
| Repeated card issuance key, including a retry after an uncertain response | `409`; the one-time PAN/CVV response is not replayed and no second card is issued. |

## Security

- Only a full employee or admin principal can open accounts or issue cards; authorization is enforced in `config/SecurityConfig.java`.
- Temporary passwords are password-hashed before persistence. Their DTO string representation redacts the value.
- JMBG and identity-document number are AES-GCM encrypted with a dedicated environment key and customer UUID context. A separate keyed HMAC of JMBG enforces uniqueness without storing it in plaintext. The opening response and audit events do not include either identifier.
- Name, address, date of birth, nationality and phone number remain regular customer columns; the opening response does not return them individually.
- PAN is encrypted and separately hashed; only last four digits are retained for later display. CVV is derived for the issuance response and is never stored. The issuance DTO redacts its `toString()` and successful responses are `no-store`.
- Audit records contain actor, action and resource identifiers, not temporary passwords or card data.
- The one-time employee issuance response is the only API response in this feature that contains full PAN/CVV. The dev seeder does not print card data; the sensitive endpoint logger records only operation category, status and duration. See [PCI DSS controls](../security/pci-dss.md).

## Configuration

Card issuance uses the bank crypto keys and card-generation services documented in [Bank card payments](bank-card-payment.md#configuration). Personal account opening additionally requires two distinct 32-byte Base64 environment keys: `CRYPTO_CUSTOMER_PII_ENCRYPTION_KEY` and `CRYPTO_CUSTOMER_PII_HASH_KEY`. The Compose service forwards these variables; do not commit their values. Customer login configuration is documented in [Bank customer authentication](bank-customer-authentication.md#configuration).

## How to try it locally

The flow tests run against H2/Flyway with MockMvc and do not require a running Bank database or real card data:

```powershell
docker compose run --rm --no-deps bank-backend mvn -B test '-Dtest=EmployeeAccountFlowTest,CustomerPiiServiceTest'
```

Run all Bank backend tests with:

```powershell
docker compose run --rm --no-deps bank-backend mvn -B test
```

## Tests

- `account/controller/EmployeeAccountFlowTest`: complete KYC input, JMBG checksum/duplicate validation, date validation, encrypted identifiers, normalized email, zero RSD balance, hashed temporary password, audit, no-store responses, one-time card data, issuance-key uniqueness, authorization and business-account rejection.
- `issuing/CardIssuingServiceTest`: card generation and persistence behavior.
- The employee browser workflow is documented in [Bank employee web portal](bank-employee-web.md); no automated browser end-to-end test is configured.