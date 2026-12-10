# Bank frontend

React/Vite frontend for the Bank card-payment page, employee portal and customer authentication page. The employee portal is available at `/employee`; customer login, initial password change and MFA setup/verification are available at `/customer`. Both call the Bank backend through the existing relative `/api` Vite proxy.

The employee UI is split between `src/components/employee/EmployeeAuth.jsx` (password and MFA phases), `EmployeeDashboard.jsx` (role-aware navigation), and the operation panels in the same directory. API request wrappers and tests live in `src/api/employeeApi.js` and `employeeApi.test.js`. TOTP QR codes are generated locally with `qrcode`.

The customer authentication flow is in `src/pages/CustomerPortal.jsx`; `src/api/customerApi.js` calls the existing customer authentication endpoints. Its short-lived tokens and unconfirmed MFA setup values stay in page memory and are cleared when the customer leaves or reloads the page. Customer profile/account dashboard screens are not included.

## Local checks

From the repository root:

```powershell
npm --prefix 'bank\frontend' test
npm --prefix 'bank\frontend' run lint
npm --prefix 'bank\frontend' run build
```

To use the UI against the local Bank API, start `docker compose --profile bank up --build --wait` from the repository root, then open `http://localhost:5171/employee` or `http://localhost:5171/customer`. Use only local development accounts and synthetic data; temporary passwords, MFA setup values, PAN/CVV and HMAC keys are displayed only in memory and are not recoverable from the frontend after hiding or leaving the screen. Customer account balances are visible to employees with a full MFA token; JMBG, document numbers and card secrets are not shown in the directory.
