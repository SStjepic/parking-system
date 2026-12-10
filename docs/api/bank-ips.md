# Bank IPS purchase API

- **Provider:** Bank
- **Consumers:** Bank payment web page and native app
- **Status:** Implemented
- **Owner:** student 4

## Authentication

Use the existing [customer API](bank-customer.md). `/api/customer/ips/**` requires a customer `FULL` JWT and `CUSTOMER_FULL`. Ownership and the payer are derived from `CustomerPrincipal.id()`; email or user IDs supplied by the app cannot choose the payer. Employee, PSP and customer phase tokens cannot pay.

## Endpoints

| Method and path | Request | Response |
| --- | --- | --- |
| POST `/api/customer/ips/preview` | `{payload}` | `IpsPreview`: previewId, recipientName, recipientAccount, amount, currency, purpose, reference, payerAccount, expiresAt |
| POST `/api/customer/ips/{paymentId}/confirm` | `{requestId}` | Preview fields plus paymentId, status, message |
| GET `/api/customer/ips/{paymentId}` | None | Same payment shape, owned by the confirming customer |
| GET `/api/bank/pay/{paymentId}/qr` | None | `{payload, expiresAt}` for an open QR purchase |
| GET `/api/bank/pay/{paymentId}/qr.png` | None | PNG of the stored IPS payload |
| GET `/api/bank/pay/{paymentId}/qr/status` | None | Bank `{status, redirectUrl}` for the waiting browser |

Public routes use the random payment ID as a purchase capability; they never expose payer identity/balances. All responses are no-store. `previewId` is the bank payment ID. Amount is a two-place RSD decimal string, expiresAt is an ISO instant. Request ID is 1–100 ASCII letters/digits/underscore/hyphen.

## Correlation and payment

Existing signed PSP initialization accepts CARD/QR. QR uses the locked converted RSD amount and first seller RSD account sorted by number. Generate PR/01/UTF-8, account checksum, positive amount, SF221 and RO model00 plus 20 random digits. Store exact payload and unique reference. Limit is 331 UTF-8 bytes; QR encoding uses ZXing/L. Validate structure on mobile and repeat it on the bank, including exact purchase comparison.

Payer is the first owned RSD account sorted by number. Lock the purchase and reserve atomically; save result, audit and callback intent in one transaction. Unique customer/request keys prevent cross-purchase replay. Repeated confirmation by the same payer returns the existing result. Another payer cannot claim a consumed payment or read its result.

Bank RESERVED maps to mobile SUCCESS; CREATED to PENDING; other bank states to FAILED. Reservation is the course success outcome. Reversal releases the reservation through existing services. No real NBS clearing/settlement is added.

## Errors and retries

400 invalid data or QR mismatch; 401 missing/invalid token; 403 wrong token phase/actor; 404 unknown/non-owned payment or no RSD account; 409 consumed purchase/key conflict; 410 expired/unavailable purchase. Insufficient funds returns 200 with FAILED and no reservation.

A timeout means unknown outcome. Query the known bank payment ID; if no result is recorded, repeat the original confirmation key. Status reads never submit payments. The native client has a 15-second timeout. Existing PSP polling, reversal and callback outbox remain available.

Sources: [NBS recommendations](https://ips.nbs.rs/PDF/pdfPreporukeValidacijaEng.pdf), [NBS QR specification](https://www.nbs.rs/export/sites/NBS_site/documents-eng/propisi/propisi-ps/instant_odobrenja_e_201810_prilog.pdf).
