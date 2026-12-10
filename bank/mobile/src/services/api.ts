import copy from '../content/sr.json';
import { validateIpsQr } from '../payments/ips';
import type {
  AccountsService,
  AuthChallenge,
  AuthService,
  Customer,
  Payment,
  PaymentPreview,
  PaymentsService,
  Session,
  StoredSession,
} from './contracts';
import { ServiceError } from './errors';

function isObject(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object';
}

function isPreview(value: unknown): value is PaymentPreview {
  return isObject(value)
    && value.currency === 'RSD'
    && [
      'previewId',
      'recipientName',
      'recipientAccount',
      'amount',
      'purpose',
      'reference',
      'payerAccount',
      'expiresAt',
    ].every((key) => typeof value[key] === 'string')
    && /^\d+\.\d{2}$/.test(value.amount as string)
    && Number.isFinite(Date.parse(value.expiresAt as string));
}

function readPayment(value: unknown): Payment {
  if (
    !isObject(value)
    || typeof value.paymentId !== 'string'
    || !['PENDING', 'SUCCESS', 'FAILED'].includes(value.status as string)
    || !isPreview(value)
  ) {
    throw new ServiceError('SERVER_ERROR', copy.errors.invalidResponse);
  }

  const payment = value as Payment;

  return {
    ...payment,
    message: payment.status === 'SUCCESS'
      ? copy.payment.successMessage
      : payment.status === 'PENDING'
        ? copy.payment.pendingMessage
        : copy.payment.declinedMessage,
  };
}

export function createBankApiServices(
  baseUrl: string,
  fetcher: typeof fetch = fetch,
  now: () => number = Date.now,
  onUnauthorized: () => void = () => {},
): {
  authService: AuthService;
  accountsService: AccountsService;
  paymentsService: PaymentsService;
} {
  const base = baseUrl.replace(/\/$/, '');

  async function request(token: string | null, path: string, body?: object): Promise<unknown> {
    if (!/^https?:\/\//.test(base)) {
      throw new ServiceError('CONFIGURATION', copy.errors.configuration);
    }

    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 15_000);

    try {
      const response = await fetcher(`${base}/customer${path}`, {
        method: body ? 'POST' : 'GET',
        headers: {
          Accept: 'application/json',
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
          ...(body ? { 'Content-Type': 'application/json' } : {}),
        },
        body: body ? JSON.stringify(body) : undefined,
        signal: controller.signal,
      });

      if (!response.ok) {
        if (response.status === 401 && !path.startsWith('/auth/')) {
          onUnauthorized();
        }

        const code = response.status === 401 ? 'UNAUTHORIZED'
          : response.status === 403 ? 'FORBIDDEN'
            : response.status === 410 ? 'EXPIRED'
              : response.status === 409 ? 'CONFLICT'
                : response.status === 404 ? 'NOT_FOUND'
                  : response.status >= 500 ? 'SERVER_ERROR'
                    : 'INVALID_REQUEST';

        const message = code === 'UNAUTHORIZED'
          ? path === '/auth/login' ? copy.errors.invalidCredentials
            : path === '/auth/mfa/verify' ? copy.errors.invalidCode
              : copy.errors.sessionExpired
          : code === 'FORBIDDEN' ? copy.errors.forbidden
            : code === 'EXPIRED' ? copy.errors.paymentExpired
              : code === 'NOT_FOUND' ? copy.errors.paymentNotFound
                : code === 'CONFLICT' ? copy.errors.requestConflict
                  : code === 'SERVER_ERROR' ? copy.errors.bankUnavailable
                    : copy.errors.invalidRequest;

        throw new ServiceError(code, message);
      }

      try {
        return await response.json();
      } catch {
        throw new ServiceError('SERVER_ERROR', copy.errors.invalidResponse);
      }
    } catch (error) {
      if (error instanceof ServiceError) throw error;

      throw new ServiceError('NETWORK', copy.errors.bankUnavailable);
    } finally {
      clearTimeout(timeout);
    }
  }

  function readToken(value: unknown, phases: string[]) {
    if (
      !isObject(value)
      || typeof value.token !== 'string'
      || !value.token
      || typeof value.expiresAt !== 'string'
      || !Number.isFinite(Date.parse(value.expiresAt))
      || !phases.includes(value.phase as string)
    ) {
      throw new ServiceError('SERVER_ERROR', copy.errors.invalidResponse);
    }

    return value as { token: string; expiresAt: string; phase: string };
  }

  async function profile(token: string): Promise<Customer> {
    const data = await request(token, '/me');

    if (!isObject(data) || typeof data.fullName !== 'string' || typeof data.email !== 'string') {
      throw new ServiceError('SERVER_ERROR', copy.errors.invalidResponse);
    }

    return { name: data.fullName, email: data.email };
  }

  async function restore(stored: StoredSession): Promise<Session> {
    if (!Number.isFinite(Date.parse(stored.expiresAt)) || Date.parse(stored.expiresAt) <= now()) {
      throw new ServiceError('UNAUTHORIZED', copy.errors.sessionExpired);
    }

    return { ...stored, customer: await profile(stored.accessToken) };
  }

  function decimal(value: unknown): string {
    if (typeof value === 'string' && /^\d+(?:\.\d+)?$/.test(value)) return value;
    if (typeof value === 'number' && Number.isFinite(value) && value >= 0) return String(value);

    throw new ServiceError('SERVER_ERROR', copy.errors.invalidResponse);
  }

  const authService: AuthService = {
    async signIn(email, password) {
      return readToken(
        await request(null, '/auth/login', { email: email.trim(), password }),
        ['PASSWORD_CHANGE', 'MFA_SETUP', 'MFA_PENDING'],
      ) as AuthChallenge;
    },

    async verifyMfa(challenge, code) {
      if (challenge.phase !== 'MFA_PENDING') {
        throw new ServiceError('INVALID_STEP', copy.errors.completeSetup);
      }

      if (Date.parse(challenge.expiresAt) <= now()) {
        throw new ServiceError('CHALLENGE_EXPIRED', copy.errors.challengeExpired);
      }

      const data = readToken(
        await request(challenge.token, '/auth/mfa/verify', { code }),
        ['FULL'],
      );

      return restore({ accessToken: data.token, expiresAt: data.expiresAt });
    },

    restoreSession: restore,
  };

  const accountsService: AccountsService = {
    async getHome(token) {
      const [customer, data] = await Promise.all([
        profile(token),
        request(token, '/accounts'),
      ]);

      if (
        !Array.isArray(data)
        || !data.every((value) => isObject(value)
          && typeof value.accountNumber === 'string'
          && typeof value.currency === 'string')
      ) {
        throw new ServiceError('SERVER_ERROR', copy.errors.invalidResponse);
      }

      const account = data
        .filter((value) => value.currency === 'RSD')
        .sort((a, b) => a.accountNumber.localeCompare(b.accountNumber))[0];

      if (!account) throw new ServiceError('NO_ACCOUNT', copy.errors.noAccount);

      return {
        customerName: customer.name,
        accountNumber: account.accountNumber,
        currency: account.currency,
        balance: decimal(account.balance),
        availableBalance: decimal(account.availableBalance),
      };
    },
  };

  const paymentsService: PaymentsService = {
    async previewQrPayment(token, rawQr) {
      validateIpsQr(rawQr);

      const data = await request(token, '/ips/preview', { payload: rawQr });

      if (!isPreview(data)) throw new ServiceError('SERVER_ERROR', copy.errors.invalidResponse);

      return data;
    },

    async confirmPayment(token, previewId, requestId) {
      return readPayment(await request(
        token,
        `/ips/${encodeURIComponent(previewId)}/confirm`,
        { requestId },
      ));
    },

    async getPaymentStatus(token, paymentId) {
      return readPayment(await request(token, `/ips/${encodeURIComponent(paymentId)}`));
    },
  };

  return { authService, accountsService, paymentsService };
}
