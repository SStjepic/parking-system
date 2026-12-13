import * as SecureStore from 'expo-secure-store';
import type { StoredSession } from '@/services/contracts';

const key = 'sep.bank.customer.session';
export const sessionStorage = {
  async read(): Promise<StoredSession | null> {
    await SecureStore.deleteItemAsync('sep.bank.demo.session');
    const raw = await SecureStore.getItemAsync(key);
    if (!raw) return null;
    try {
      const value = JSON.parse(raw);
      if (typeof value?.accessToken === 'string' && typeof value?.expiresAt === 'string') return value;
    } catch { /* An obsolete or malformed session must not block sign-in. */ }
    await SecureStore.deleteItemAsync(key);
    return null;
  },
  async write(session: StoredSession): Promise<void> {
    await SecureStore.setItemAsync(key, JSON.stringify({ accessToken: session.accessToken, expiresAt: session.expiresAt }));
  },
  async clear(): Promise<void> { await SecureStore.deleteItemAsync(key); },
};
