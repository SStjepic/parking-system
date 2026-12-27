# Merchant Dashboard Frontend

The frontend is a React application built with Vite. Merchant users can manage their payment methods from the dashboard after signing in.

## Local Development

Install dependencies and start the development server from this directory:

```bash
npm install
npm run dev
```

The Vite server defaults to port `5173`. Requests to `/api` are proxied to `http://localhost:8083`; set `API_PROXY_TARGET` to use a different backend URL. The `PORT` environment variable changes the frontend port. Set `VITE_USE_POLLING=true` if the development environment requires polling for file changes.

Available checks:

```bash
npm run lint
npm run build
```

## Merchant Payment Methods

`MerchantDashboardPage` renders the `PaymentMethodsSection`, which loads the merchant's payment-method catalog and current state from `GET /api/merchant/payment-methods`. Each method response supplies a `fields` array (`name`, `label`, `type`, `required`, and `maxLength`); the section uses this metadata to render the appropriate configuration form instead of hard-coding form fields in the UI.

The current methods are `CARD` and `QR`. Both require an `accountNumber`; QR also requires a `receiverName`. The frontend checks required fields before saving and displays server-side field errors beside their inputs. Merchants can save configuration and optionally activate a method, or activate/deactivate an already configured method. The UI reflects method availability and prevents deactivation when the backend reports that it cannot be deactivated (for example, when it is the merchant's only active method).

The backend API, payload examples, validation rules, and audit behavior are documented in [the backend README](../backend/README.md).

## API Requests and Session Security

The shared client in `src/api/client.js` sends same-origin requests with the browser's session cookie. Before non-`GET` requests it obtains the CSRF cookie from `/api/auth/csrf` when needed and sends it in the `X-XSRF-TOKEN` header. HTTP `401` responses invoke the configured unauthorized handler. API errors expose their status and field-error map to the dashboard, and their displayed message accepts either a `message` or a Spring `detail` response property.
