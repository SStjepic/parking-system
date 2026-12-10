# Bank employee web client → Bank employee operations API

- **Provider:** Bank backend
- **Consumer(s):** Bank employee web client (`bank/frontend`, implemented)
- **Status:** Implemented
- **Owners:** student 2

## Authentication

Employee routes require a valid full employee or administrator bearer token. Merchant configuration routes require a full administrator token and a fresh, unused TOTP code in `X-Step-Up-Code` for every mutation. Employee and customer principals are separate; an employee token cannot access customer self-service data.

## Endpoints

### `GET /api/employee/customers`

Returns a paginated, searchable directory of bank customers and their accounts. Available to employees and administrators with a full MFA token; every read is audited. Idempotent: yes.

Query parameters:

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `q` | string | no | Case-insensitive search in customer name and email; at most 100 characters. |
| `type` | enum | no | `INDIVIDUAL` or `BUSINESS`. |
| `page` | integer | no | Zero-based page, default `0`, maximum `10000`. |
| `size` | integer | no | Page size, default `20`, range `1`–`100`. |

Response `200 OK`:

| Field | Type | Description |
| --- | --- | --- |
| `items[].id` | UUID | Customer identifier. |
| `items[].customerType` | string | `INDIVIDUAL` or `BUSINESS`. |
| `items[].fullName`, `items[].email`, `items[].createdAt` | string | Basic customer details and registration time. |
| `items[].accounts[]` | array | Accounts with UUID, account number, currency, ledger balance and available balance (`balance - reservedBalance`). |
| `page`, `size`, `totalElements`, `totalPages`, `hasNext` | number/boolean | Pagination metadata. |

The response uses `Cache-Control: no-store`. It never contains JMBG, identity-document numbers, PAN or CVV. Account balance access is intentionally available to all full-token employees and administrators, and each directory page is audited without recording the search text.

Errors:

| Status | When |
| --- | --- |
| `400` | Search text or pagination is outside its allowed bounds. |
| `401` | Missing or invalid employee token. |
| `403` | Token is not a full employee or administrator token. |

### `POST /api/admin/employees`

Creates an employee using the same required identity, address, contact and document fields as personal-customer onboarding. Requires a full administrator token and a fresh, unused TOTP code in `X-Step-Up-Code`. JMBG must be valid and match the date of birth; email and JMBG must be unique. Idempotent: no.

Request fields are `firstName`, `lastName`, `jmbg`, `dateOfBirth`, `nationality`, `country`, `city`, `street`, `streetNumber`, `postalCode`, `email`, `phoneNumber`, `identificationDocumentType`, `identificationDocumentNumber` and `identificationDocumentExpiryDate`. Dates use ISO `YYYY-MM-DD`; document type is `IDENTITY_CARD` or `PASSPORT`.

The response includes the employee's safe directory view and a temporary password shown only once with `Cache-Control: no-store`. JMBG and document number are encrypted at rest using the employee UUID as encryption context; the JMBG digest is keyed and unique. Identity-document numbers and JMBG are not returned by the employee directory endpoint.

### `POST /api/employee/businesses`

Creates a business customer and its first RSD account. Idempotent: no; duplicate email or tax ID returns `409` rather than creating another customer/account.

Call this endpoint separately for every legal entity. For a PSP and a parking service, create two different `BUSINESS` customers with their own PIB, email and RSD account.

Request:

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `businessName` | string | yes | Legal/display name, 1–255 characters. |
| `taxId` | string | yes | Serbian PIB; nine digits after optional spaces/hyphens are removed. |
| `email` | string | yes | Valid email, at most 254 characters; trimmed and lowercased before storage. |

Response `201 Created`:

| Field | Type | Description |
| --- | --- | --- |
| `customer.id` | UUID | New business customer identifier. |
| `customer.businessName` | string | Stored business name. |
| `customer.email` | string | Normalized email. |
| `customer.taxId` | string | Canonical nine-digit PIB. |
| `account.id` | UUID | New account identifier. |
| `account.accountNumber` | string | Generated and validated bank account number. |
| `account.currency` | string | Always `RSD`. |
| `account.balance` | decimal | Initially zero. |

The response uses `Cache-Control: no-store`; it does not include a temporary password. The new business account has zero reserved balance as well.

Errors:

| Status | When |
| --- | --- |
| `400` | Missing/invalid request fields or invalid PIB checksum. |
| `401` | Missing or invalid employee token. |
| `403` | Token lacks full employee/admin authority. |
| `409` | Email or PIB already belongs to a bank customer. |

### `POST /api/employee/accounts/{accountId}/deposits`

Records a positive employee-entered deposit on an existing account. Requires a full employee or administrator token, an `Idempotency-Key` UUID, and a fresh unused TOTP code in `X-Step-Up-Code` for a new deposit. Idempotent: repeating the same key with the same employee and payload returns the original result; reusing it for a different request returns `409`.

Request:

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `amount` | decimal string | yes | Positive amount; at most four fractional digits and no more fractional digits than the currency permits. |
| `currency` | string | yes | Three-letter uppercase ISO 4217 currency; must match the account. |
| `description` | string | yes | Reason or reference, 1–250 characters. |

Response `201 Created` (first successful request) or `200 OK` (idempotent replay):

| Field | Type | Description |
| --- | --- | --- |
| `depositId`, `accountId` | UUID | Identifiers for the posting and credited account. |
| `amount`, `currency` | string | Posted positive amount and currency. |
| `balanceBefore`, `balanceAfter` | decimal string | Ledger balance immediately before and after the posting. |
| `createdAt` | timestamp | Posting time in UTC. |

The response uses `Cache-Control: no-store`. The posting, account balance update and audit event commit atomically; reserved funds are not changed. The same idempotency key and payload return the original result without consuming another TOTP step. A key used with another employee or different account/payload is rejected. The employee portal refreshes the directory after a successful posting.

Errors:

| Status | When |
| --- | --- |
| `400` | Missing/invalid amount, description or currency, currency does not match the account, or amount exceeds currency precision. |
| `401` | Missing or invalid employee token. |
| `403` | Token is not full, employee is inactive/locked, or the new posting's TOTP is missing, invalid, stale or replayed. |
| `404` | Account does not exist. |
| `409` | Idempotency key was already used by another employee or for a different request. |

This endpoint records a deposit entered by an employee after the funds have been verified through the bank's applicable process; it does not receive or verify cash or an external bank transfer.

### `POST /api/admin/merchants`

Creates the Bank API identity for an already registered PSP customer. The PSP identity is separate from seller accounts and can be used to initiate payments for any registered business customer. Only one merchant credential is allowed per PSP. Idempotent: no.

Headers: `Authorization: Bearer <full-admin-token>`, `X-Step-Up-Code: <fresh-six-digit-TOTP>`.

Request:

| Field | Type | Required | Description |
| --- | --- | --- | --- |
| `pspTaxId` | string | yes | PIB of the registered PSP `BUSINESS` customer with an RSD account. |
| `callbackUrl` | string | yes | Absolute HTTP(S) URL, at most 512 characters; host required, user-info/fragment forbidden. |

Response `201 Created`:

| Field | Type | Description |
| --- | --- | --- |
| `merchantId` | string | Generated identifier with the `MRC-` prefix. |
| `name` | string | Registered PSP business name. |
| `hmacKey` | string | Generated 32-byte Base64 HMAC key, returned once. |
| `callbackUrl` | string | Configured Bank → PSP callback endpoint. |

The response uses `Cache-Control: no-store`. The key is encrypted at rest; the API does not provide a key-read endpoint.

Errors:

| Status | When |
| --- | --- |
| `400` | Invalid PIB/URL or no RSD account is available. |
| `401` | Missing or invalid employee token. |
| `403` | Caller is not a full admin, or step-up is missing, invalid, stale or replayed. |
| `404` | PIB does not identify a registered business customer. |
| `409` | The PSP already has a Bank merchant credential. |

### `POST /api/admin/merchants/{merchantId}/key-rotation`

Replaces the merchant's current HMAC key; the old key becomes invalid when the change commits. Idempotent: no; every successful request generates a different key.

Headers: `Authorization: Bearer <full-admin-token>`, `X-Step-Up-Code: <fresh-six-digit-TOTP>`.

Response `200 OK`:

| Field | Type | Description |
| --- | --- | --- |
| `merchantId` | string | The PSP merchant identifier. |
| `hmacKey` | string | New 32-byte Base64 key, returned once. |

The response uses `Cache-Control: no-store`.

Errors:

| Status | When |
| --- | --- |
| `401` | Missing or invalid employee token. |
| `403` | Caller is not a full admin, or step-up is missing, invalid, stale or replayed. |
| `404` | Merchant ID is unknown. |

## Statuses and state transitions

No additional customer or merchant lifecycle statuses are introduced. A key rotation replaces the single stored encrypted key; only the currently stored key authenticates PSP requests.

## Timeouts, retries, failure handling

These are synchronous Bank operations and make no outbound HTTP call. Create/rotation are not replayable: if a one-time credential response is lost, the old key cannot be recovered; an administrator must perform another rotation with a new TOTP step. Do not retry create blindly because it provisions another merchant ID.

## Example

Business account request:

```json
{
  "businessName": "Parking Company",
  "taxId": "123456788",
  "email": "finance@parking.example"
}
```

Merchant registration request:

```json
{
  "pspTaxId": "123456788",
  "callbackUrl": "https://psp.example.test/api/bank/callback"
}
```

Merchant registration response:

```json
{
  "merchantId": "MRC-ABCDEFGHJKLM",
  "name": "Parking Company",
  "hmacKey": "<one-time-generated-32-byte-base64-key>",
  "callbackUrl": "https://psp.example.test/api/bank/callback"
}
```