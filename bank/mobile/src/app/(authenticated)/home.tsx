import copy from '@/content/en.json';
import { useState } from 'react';
import { useRouter } from 'expo-router';
import { Text, View } from 'react-native';
import { useAuth } from '@/auth/AuthProvider';
import { Button } from '@/components/Button';
import { ErrorView } from '@/components/ErrorView';
import { Screen } from '@/components/Screen';
import { usePaymentPreview } from '@/payments/usePaymentPreview';
import { demoPayments } from '@/services/mock';
import { errorMessage } from '@/services/errors';
import { ui } from '@/theme/tokens';

export default function Home() {
  const { session, signOut } = useAuth();
  const { busy, error, previewQr } = usePaymentPreview();
  const [logoutError, setLogoutError] = useState<string | null>(null);
  const [leaving, setLeaving] = useState(false);
  const router = useRouter();
  if (!session) return null;

  async function logout() {
    setLeaving(true);
    try { await signOut(); }
    catch (cause) { setLogoutError(errorMessage(cause)); }
    finally { setLeaving(false); }
  }

  return <Screen>
    <View style={ui.row}><Text style={ui.title}>{copy.home.greeting.replace('{name}', session.customer.name.split(' ')[0])}</Text>
      <Text style={ui.subtitle}>{copy.home.subtitle}</Text></View>
    <View style={ui.card}>
      <Text style={ui.muted}>{copy.home.account}</Text>
      <Text style={ui.heading}>{session.customer.name}</Text>
      <Text selectable style={ui.body}>{session.customer.accountNumber}</Text>
      <Button title={copy.home.scan} onPress={() => router.push('/(authenticated)/scan')} disabled={busy || leaving} />
    </View>
    <View style={ui.card}>
      <Text style={ui.heading}>{copy.home.transactions}</Text>
      {demoPayments.map((item) => <Button key={item.payload} title={item.label}
        onPress={() => void previewQr(item.payload)} disabled={busy || leaving} secondary />)}
      <ErrorView message={error} />
    </View>
    <ErrorView message={logoutError} />
    <Button title={copy.home.signOut} onPress={() => void logout()} loading={leaving} disabled={busy} secondary />
  </Screen>;
}
