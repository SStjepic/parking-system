# Bank IPS payments

- **Owner:** student 4
- **Systems:** bank backend, bank web payment page, bank mobile
- **Status:** Customer authentication and IPS integrated; PSP/parking end-to-end integration remains external
- **Spec:** KT1 student 4: NBS IPS generator/validator, QR payment and bank mobile scan/confirmation

## Flow

1. PSP signs existing initialization with `method: QR`; bank identifies the seller by PIB and locks original/converted RSD amounts.
2. Bank stores one PR payload/reference and returns the existing payment URL. The page selects card or QR from `method`.
3. Browser displays the PNG and polls status. Mobile validates the scanned structure locally and asks the bank for a verified preview.
4. Customer confirms with a stable request key. The bank derives the payer from authenticated identity, locks the payment and reserves available RSD funds.
5. Bank persists the terminal result and callback outbox atomically. Browser and mobile read the result. Existing signed PSP status/reversal remain available.

See [API contract](../api/bank-ips.md) and [ADR 0024](../decisions/0024-ips-payment-flow.md). Reservation is the course success outcome; there is no real NBS connection or settlement.

## Validation, security and failures

- PR profile, required fields, duplicates, tags, UTF-8 size, account checksum, positive amount up to RSD999999999999.99, text limits, RO/RL exclusivity and model 97 are checked on both sides. Backend accepts only the stored purchase payload.
- The original customer can reconcile a repeated confirmation; a different customer cannot claim it or read its result. Public capability URLs expose purchase information without payer identity.
- Same-payment concurrency reserves once. Different purchases compete through the existing conditional balance update. Customer/request uniqueness rejects cross-purchase replay.
- Insufficient funds is a terminal failure with an outbox event and no reservation. Expiry, reversal and callback delivery use existing bank services.
- Timeout/network failure means unknown outcome. Query the known payment ID and retain the request key. No automatic new purchase or payment is submitted.
- No PAN/CVV, token, credentials or raw QR body is logged by this feature. Reservation/failure uses the existing audit service.

## Development configuration and seed

`application-dev.properties` automatically supplements default properties; do not duplicate defaults. Use `dev,postgresql`, distinct runtime/migrator roles, and existing keys. Do not change exchange-rate provider/rules/settings for this feature.

Local ignored `app.seed.ips-temporary-password` enables two extra fixtures: `ips-funded@dev.local` (RSD10000) and `ips-low@dev.local` (RSD10). Configure a password satisfying bank policy. It is hashed only on first creation; no plaintext password is logged. First login/password change/TOTP setup happens on `/customer`; subsequent login uses native TOTP verification. Existing team fixtures remain. Repeated seed does not reset credentials, MFA, balances, reservations or existing PSP settings.

Native requires reachable API/web URLs; see [mobile setup](bank-mobile.md). Customer/IPS routes require the existing UUID principal with CUSTOMER_FULL; there is no email-role mobile auth bypass.

## Database initialization

Normal Flyway migrations include V14, which adds IPS fields/constraints to the shared bank transaction. Keep that schema migration. There is no legacy-history reconciliation script or special out-of-order startup procedure in this implementation.

For disposable local development data, a fresh bank database is populated by the normal migrations and idempotent development seed. Recreating a local database clears its passwords, MFA enrollments and transactions; keep any data needed by teammates separately. Do not remove other systems' volumes or Maven/node caches as part of a bank database reset.

## Verification

Backend customer-token IPS tests cover phases, invalid/expired/disabled customers, ownership, duplicate/concurrent reservation, tampered payload, insufficient funds, expiry, reversal and outbox. Seed tests cover credential initialization and preservation across reruns. Existing bank card/authentication/employee/FX regressions remain required. Native API tests cover login phases, TOTP, session restore, account mapping and payment ambiguity; web tests/lint/build and both native exports are required.



## Manual test

Use Node24, Java21 and the existing ignored `bank/backend/src/main/resources/application-dev.properties`. The dev profile supplements default properties; exchange-rate configuration is unchanged.

From the repository root:

```sh
docker compose --profile bank up --build --wait
```

Open `http://localhost:5171/employee` for employee provisioning, or use seeded `ips-funded@dev.local` and `ips-low@dev.local`. Their initial password is the local `app.seed.ips-temporary-password` value. On `http://localhost:5171/customer`, change the temporary password, import the TOTP QR/key into an authenticator and confirm setup. Subsequent logins use the new password and a fresh authenticator code. Wait for the next 30-second code after web enrollment: an already accepted TOTP step cannot be reused for mobile login. The seed does not reset an existing password or MFA enrollment.

### Phone connectivity

The base Compose file publishes bank ports on loopback. To test a physical phone on the same Wi-Fi, choose the computer's LAN IP and add a local override outside Git, for example `/tmp/sep-bank-mobile.yaml`:

```yaml
services:
  bank-backend:
    ports:
      - "192.168.1.20:18081:8081"
  bank-frontend:
    ports:
      - "192.168.1.20:15171:5171"
```

Replace the example IP with the computer's actual LAN address. These additional ports retain the default desktop loopback ports. Start with:

```sh
docker compose -f docker-compose.yaml -f /tmp/sep-bank-mobile.yaml --profile bank up -d --wait
```

Set `bank/mobile/.env.local`:

```text
EXPO_PUBLIC_BANK_API_URL=http://192.168.1.20:18081/api
EXPO_PUBLIC_BANK_WEB_URL=http://192.168.1.20:15171
```

For an Android emulator on the same computer, `http://10.0.2.2:8081/api` and `http://10.0.2.2:5171` reach the normal desktop ports. Physical phones use the reachable LAN/gateway addresses. Use HTTPS outside local development.

From `bank/mobile`, run `npm ci`, then `npm start` and open compatible Expo Go. Restart Metro after changing environment variables. Sign in with the prepared customer's password and TOTP. Initial password change/MFA enrollment remain on the web. Metro tunneling does not expose the bank API.

### Create a QR purchase

Use Bash in the repository root. Load the existing local seed's PSP identity, seller PIB and decoded HMAC key into shell variables without printing credentials:

```bash
source bank/scripts/dev-api.sh

mapfile -t bank_seed_config < <(python3 - <<'PYTHON'
from pathlib import Path
import base64
values = {}
for line in Path('bank/backend/src/main/resources/application-dev.properties').read_text().splitlines():
    if line.strip() and not line.lstrip().startswith('#') and '=' in line:
        key, value = line.split('=', 1)
        values[key.strip()] = value.strip()
print(values['app.seed.psp.merchant-id'])
print(values['app.seed.parking.tax-id'])
print(base64.b64decode(values['app.seed.psp.hmac-key']).decode())
PYTHON
)

PSP_ID=${bank_seed_config[0]}
SELLER_TAX_ID=${bank_seed_config[1]}
PSP_KEY=${bank_seed_config[2]}
unset bank_seed_config

payment_url 250.00 RSD QR
```

This reads the literal development seed values supplied in the local properties file; for other configurations set the helper's PSP variables to the matching configured values. Open the printed URL on the computer. Scan its QR in the phone app, review recipient/amount/reference, confirm and observe the browser change to success. Available funds decrease by the reserved amount. Use a new purchase and `ips-low@dev.local` to verify insufficient funds. Rechecking an existing result does not submit a new payment. Existing `payment_url 250.00 RSD` still creates CARD.

The redirect to PSP is separate from the bank reservation result; PSP/parking integration must be available for the complete merchant flow.
