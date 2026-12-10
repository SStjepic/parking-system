# Bank frontend

React/Vite frontend for the Bank card-payment page and employee portal. The employee portal is available at `/employee`; it calls the Bank backend through the existing relative `/api` Vite proxy and includes employee operations plus a paginated customer/account directory.

The employee UI is split between `src/components/employee/EmployeeAuth.jsx` (password and MFA phases), `EmployeeDashboard.jsx` (role-aware navigation), and the operation panels in the same directory. API request wrappers and tests live in `src/api/employeeApi.js` and `employeeApi.test.js`. TOTP QR codes are generated locally with `qrcode`.

## Local checks

From the repository root:

```powershell
npm --prefix 'bank\frontend' test
npm --prefix 'bank\frontend' run lint
npm --prefix 'bank\frontend' run build
```

To use the UI against the local Bank API, start `docker compose --profile bank up --build --wait` from the repository root, then open `http://localhost:5171/employee`. Use only local development accounts and synthetic data; temporary passwords, MFA setup values, PAN/CVV and HMAC keys are displayed only in memory and are not recoverable from the frontend after hiding or leaving the screen. Customer account balances are visible to employees with a full MFA token; JMBG, document numbers and card secrets are not shown in the directory.
