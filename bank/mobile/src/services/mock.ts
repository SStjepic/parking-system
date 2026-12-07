import copy from '../content/en.json';
import type { AuthService, Customer, MfaChallenge, Payment, PaymentPreview, PaymentsService, Session } from './contracts';
import { ServiceError } from './errors';

export const demoPayments = [
  { label: copy.home.successfulPayment, payload: 'SEP-DEMO:SUCCESS' },
  { label: copy.home.insufficientFunds, payload: 'SEP-DEMO:FAILED' },
  { label: copy.home.delayedConfirmation, payload: 'SEP-DEMO:PENDING' },
] as const;

// Demo credentials and tokens are fixtures, not an authentication mechanism.
export function createMockServices(now: () => number = Date.now): {
  authService: AuthService;
  paymentsService: PaymentsService;
} {
  const customers: Customer[] = [
    { id: 'ana', name: 'Ana Petrovic', accountNumber: '000-0000000000001-00' },
    { id: 'marko', name: 'Marko Jovanovic', accountNumber: '000-0000000000002-00' },
  ];
  const enrolled = new Set(['ana']);
  const revoked = new Set<string>();
  const challenges = new Map<string, MfaChallenge & { customer: Customer; failures: number }>();
  const previews = new Map<string, { preview: PaymentPreview; owner: string; scenario: string }>();
  const payments = new Map<string, { payment: Payment; owner: string; settlesAt: number }>();
  const requests = new Map<string, { previewId: string; paymentId: string }>();
  const confirmedPreviews = new Map<string, string>();
  let sequence = 0;
  const id = (prefix: string) => `${prefix}-${++sequence}`;

  function sessionFor(token: string): Session {
    const [prefix, customerId, expiry, nonce] = token.split(':');
    const customer = customers.find((item) => item.id === customerId);
    if (prefix !== 'demo' || !nonce || !customer || !/^\d+$/.test(expiry ?? '') ||
        Number(expiry) <= now() || revoked.has(token)) {
      throw new ServiceError('UNAUTHORIZED', copy.errors.sessionExpired);
    }
    return { accessToken: token, expiresAt: new Date(Number(expiry)).toISOString(), customer: { ...customer } };
  }

  function finishMfa(challengeId: string, code: string, expected: MfaChallenge['nextStep']): Session {
    const challenge = challenges.get(challengeId);
    if (!challenge || Date.parse(challenge.expiresAt) <= now()) {
      challenges.delete(challengeId);
      throw new ServiceError('CHALLENGE_EXPIRED', copy.errors.challengeExpired);
    }
    if (challenge.nextStep !== expected) {
      throw new ServiceError('INVALID_STEP', copy.errors.invalidMfaStep);
    }
    if (code !== '123456') {
      challenge.failures++;
      if (challenge.failures >= 5) challenges.delete(challengeId);
      throw new ServiceError('INVALID_CODE', challenge.failures >= 5
        ? copy.errors.tooManyAttempts : copy.errors.invalidCode);
    }
    challenges.delete(challengeId);
    enrolled.add(challenge.customer.id);
    const token = `demo:${challenge.customer.id}:${now() + 15 * 60_000}:${id('session')}`;
    return sessionFor(token);
  }

  const authService: AuthService = {
    async signIn(username, password) {
      const customer = customers.find((item) => `${item.id}@example.com` === username.trim().toLowerCase());
      if (!customer || password !== 'demo-password') {
        throw new ServiceError('INVALID_CREDENTIALS', copy.errors.invalidCredentials);
      }
      const challenge: MfaChallenge = {
        challengeId: id('challenge'),
        nextStep: enrolled.has(customer.id) ? 'MFA_VERIFY' : 'MFA_SETUP',
        expiresAt: new Date(now() + 5 * 60_000).toISOString(),
      };
      challenges.set(challenge.challengeId, { ...challenge, customer, failures: 0 });
      return { ...challenge };
    },
    async verifyMfa(challengeId, code) { return finishMfa(challengeId, code, 'MFA_VERIFY'); },
    async confirmMfaEnrollment(challengeId, code) { return finishMfa(challengeId, code, 'MFA_SETUP'); },
    async restoreSession(token) { return sessionFor(token); },
    async signOut(token) { revoked.add(token); },
  };

  const paymentsService: PaymentsService = {
    async previewQrPayment(token, rawQr) {
      const session = sessionFor(token);
      const fixture = demoPayments.find((item) => item.payload === rawQr.trim());
      if (!fixture) {
        throw new ServiceError('INVALID_QR', copy.errors.invalidQr);
      }
      const preview: PaymentPreview = {
        previewId: id('preview'), recipientName: 'Parking Service',
        recipientAccount: '000-0000000000099-00',
        amount: fixture.payload.endsWith('FAILED') ? '999999.00' : '100.00', currency: 'RSD',
        purpose: 'Parking payment', reference: id('parking'),
        payerAccount: session.customer.accountNumber,
        expiresAt: new Date(now() + 5 * 60_000).toISOString(),
      };
      previews.set(preview.previewId, { preview, owner: session.customer.id, scenario: fixture.payload });
      return { ...preview };
    },
    async confirmPayment(token, previewId, requestId) {
      const session = sessionFor(token);
      if (!requestId || requestId.length > 100) throw new ServiceError('INVALID_REQUEST', copy.errors.invalidRequest);
      const key = `${session.customer.id}:${requestId}`;
      const existing = requests.get(key);
      if (existing && existing.previewId !== previewId) {
        throw new ServiceError('CONFLICT', copy.errors.requestConflict);
      }
      const record = previews.get(previewId);
      if (!record || record.owner !== session.customer.id) throw new ServiceError('NOT_FOUND', copy.errors.paymentNotFound);
      const previousId = existing?.paymentId ?? confirmedPreviews.get(previewId);
      if (previousId) {
        requests.set(key, { previewId, paymentId: previousId });
        return { ...payments.get(previousId)!.payment };
      }
      if (Date.parse(record.preview.expiresAt) <= now()) throw new ServiceError('EXPIRED', copy.errors.paymentExpired);
      const status = record.scenario === 'SEP-DEMO:PENDING' ? 'PENDING'
        : record.scenario === 'SEP-DEMO:FAILED' ? 'FAILED' : 'SUCCESS';
      const payment: Payment = {
        ...record.preview, paymentId: id('payment'), status,
        message: status === 'PENDING' ? copy.payment.pendingMessage
          : status === 'FAILED' ? copy.payment.failedMessage : copy.payment.successMessage,
      };
      payments.set(payment.paymentId, { payment, owner: session.customer.id, settlesAt: now() + 5_000 });
      requests.set(key, { previewId, paymentId: payment.paymentId });
      confirmedPreviews.set(previewId, payment.paymentId);
      return { ...payment };
    },
    async getPaymentStatus(token, paymentId) {
      const session = sessionFor(token);
      const record = payments.get(paymentId);
      if (!record || record.owner !== session.customer.id) throw new ServiceError('NOT_FOUND', copy.errors.paymentNotFound);
      if (record.payment.status === 'PENDING' && now() >= record.settlesAt) {
        record.payment.status = 'SUCCESS';
        record.payment.message = copy.payment.confirmedMessage;
      }
      return { ...record.payment };
    },
  };
  return { authService, paymentsService };
}
