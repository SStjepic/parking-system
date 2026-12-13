import copy from '@/content/sr.json';
import { useCallback, useRef, useState } from 'react';
import { useFocusEffect, useRouter } from 'expo-router';
import { Text, View } from 'react-native';
import { useAuth } from '@/auth/AuthProvider';
import { Button } from '@/components/Button';
import { ErrorView } from '@/components/ErrorView';
import { Screen } from '@/components/Screen';
import { LoadingView } from '@/components/LoadingView';
import { accountsService } from '@/services';
import type { BankHome } from '@/services/contracts';
import { errorMessage } from '@/services/errors';
import { ui } from '@/theme/tokens';

export default function Home() {
  const { session, signOut } = useAuth();
  const [logoutError, setLogoutError] = useState<string | null>(null);
  const [leaving, setLeaving] = useState(false);
  const router = useRouter();
  const [home, setHome] = useState<BankHome | null>(null);
  const [accountError, setAccountError] = useState<string | null>(null);
  const active = useRef(false);
  const loadHome = useCallback(async () => {
    if (!session) return;
    try {
      const data = await accountsService.getHome(session.accessToken);
      if (active.current) { setHome(data); setAccountError(null); }
    } catch (cause) {
      if (active.current) { setHome(null); setAccountError(errorMessage(cause)); }
    }
  }, [session]);
  useFocusEffect(useCallback(() => {
    active.current = true;
    void loadHome();
    return () => { active.current = false; };
  }, [loadHome]));
  if (!session) return null;

  async function logout() {
    setLeaving(true);
    try { await signOut(); }
    catch (cause) { setLogoutError(errorMessage(cause)); }
    finally { setLeaving(false); }
  }

  return <Screen>
    <View style={ui.row}><Text style={ui.title}>{copy.home.greeting.replace('{name}', (home?.customerName ?? session.customer.name).split(' ')[0])}</Text>
      <Text style={ui.subtitle}>{copy.home.subtitle}</Text></View>
    {!home && !accountError && <LoadingView />}
    <ErrorView message={accountError} onRetry={() => void loadHome()} />
    {home && <View style={ui.card}>
      <Text style={ui.muted}>{copy.home.account}</Text>
      <Text style={ui.heading}>{home.customerName}</Text>
      <Text selectable style={ui.body}>{home.accountNumber}</Text>
      <Text style={ui.body}>{copy.home.balance}: {home.balance} {home.currency}</Text>
      <Text style={ui.heading}>{copy.home.available}: {home.availableBalance} {home.currency}</Text>
      <Button title={copy.home.scan} onPress={() => router.push('/(authenticated)/scan')} disabled={leaving} />
    </View>}
    <ErrorView message={logoutError} />
    <Button title={copy.home.signOut} onPress={() => void logout()} loading={leaving} disabled={leaving} secondary />
  </Screen>;
}
