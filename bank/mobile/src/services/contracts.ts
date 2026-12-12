export type Customer = { name: string; email: string };
export type StoredSession = { accessToken: string; expiresAt: string };
export type Session = StoredSession & { customer: Customer };
export type BankHome = {
  customerName: string; accountNumber: string; currency: string;
  balance: string; availableBalance: string;
};
export interface AccountsService { getHome(token: string): Promise<BankHome>; }
export type AuthChallenge = {
  token: string; phase: 'PASSWORD_CHANGE' | 'MFA_SETUP' | 'MFA_PENDING'; expiresAt: string;
};
export interface AuthService {
  signIn(email: string, password: string): Promise<AuthChallenge>;
  verifyMfa(challenge: AuthChallenge, code: string): Promise<Session>;
  restoreSession(stored: StoredSession): Promise<Session>;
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
