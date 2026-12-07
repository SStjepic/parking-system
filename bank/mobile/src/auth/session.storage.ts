import * as SecureStore from 'expo-secure-store';

const key = 'sep.bank.demo.session';

export const sessionStorage = {
  async read(): Promise<string | null> {
    return SecureStore.getItemAsync(key);
  },
  async write(token: string): Promise<void> {
    await SecureStore.setItemAsync(key, token);
  },
  async clear(): Promise<void> {
    await SecureStore.deleteItemAsync(key);
  },
};
