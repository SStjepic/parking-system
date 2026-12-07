export type Customer = {
  id: string;
  name: string;
  accountNumber: string;
};

export type Session = {
  accessToken: string;
  expiresAt: string;
  customer: Customer;
};

export type MfaChallenge = {
  challengeId: string;
  nextStep: 'MFA_SETUP' | 'MFA_VERIFY';
  expiresAt: string;
};

export interface AuthService {
  signIn(username: string, password: string): Promise<MfaChallenge>;
  confirmMfaEnrollment(challengeId: string, code: string): Promise<Session>;
  verifyMfa(challengeId: string, code: string): Promise<Session>;
  restoreSession(token: string): Promise<Session>;
  signOut(token: string): Promise<void>;
}

export type PaymentPreview = {
  previewId: string;
  recipientName: string;
  recipientAccount: string;
  amount: string;
  currency: 'RSD';
  purpose: string;
  reference: string;
  payerAccount: string;
  expiresAt: string;
};

export type Payment = PaymentPreview & {
  paymentId: string;
  status: 'PENDING' | 'SUCCESS' | 'FAILED';
  message: string;
};

export interface PaymentsService {
  previewQrPayment(token: string, rawQr: string): Promise<PaymentPreview>;
  confirmPayment(token: string, previewId: string, requestId: string): Promise<Payment>;
  getPaymentStatus(token: string, paymentId: string): Promise<Payment>;
}
