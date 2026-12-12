# Bank mobile application contract

- **Status:** Implemented against existing customer and IPS APIs
- **Owner:** student 4

The app uses [customer authentication/self-service](bank-customer.md) and [IPS](bank-ips.md). All services use HTTP; runtime mock accounts/tokens/payments were removed.

Sign-in sends email/password and receives a phase token. MFA_PENDING opens TOTP verification; FULL verification response opens the native session. PASSWORD_CHANGE/MFA_SETUP opens an instruction with the customer web portal URL. Initial enrollment, password change, registration and QR provisioning are not native features.

Native session fields are accessToken, expiresAt and customer name/email read from `/me`. Phase tokens stay in memory; SecureStore holds full accessToken/expiresAt. Restore validates expiry locally and calls `/me`. Logout deletes local data; no server-side logout or refresh-token endpoint is invented.

Home combines `/me` and `/accounts`, selects the first RSD account sorted by number and displays the backend's ledger/available balances. No client-side money calculation. Payment preview/confirmation/status retain the existing typed service contract and stable request key.

`EXPO_PUBLIC_BANK_API_URL` includes `/api`. `EXPO_PUBLIC_BANK_WEB_URL` identifies the frontend origin, which may use a different port. Missing configuration is shown as a configuration error. Tokens and credentials never appear in URLs.
