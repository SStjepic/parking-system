import copy from '../content/sr.json';
import { createBankApiServices } from './api';

const apiUrl = process.env.EXPO_PUBLIC_BANK_API_URL ?? '';
export const bankWebUrl = process.env.EXPO_PUBLIC_BANK_WEB_URL ?? '';
export const configurationError = !/^https?:\/\//.test(apiUrl) || !/^https?:\/\//.test(bankWebUrl)
  ? copy.errors.configuration : null;
export const customerPortalUrl = `${bankWebUrl.replace(/\/$/, '')}/customer`;
let invalidateSession: () => void = () => {};
export function setSessionInvalidator(handler: () => void) {
  invalidateSession = handler;
  return () => { invalidateSession = () => {}; };
}
export const { authService, accountsService, paymentsService } = createBankApiServices(
  apiUrl, fetch, Date.now, () => invalidateSession());
