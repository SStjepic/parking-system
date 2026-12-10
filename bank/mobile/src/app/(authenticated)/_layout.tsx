import copy from '@/content/sr.json';
import { Stack } from 'expo-router';
import { useAuth } from '@/auth/AuthProvider';
import { PaymentDraftProvider } from '@/payments/PaymentDraftProvider';
import { colors } from '@/theme/tokens';

export default function AuthenticatedLayout() {
  const { session } = useAuth();
  return <PaymentDraftProvider key={session?.accessToken}>
    <Stack screenOptions={{ headerStyle: { backgroundColor: colors.background },
      headerTintColor: colors.text, headerShadowVisible: false }}>
      <Stack.Screen name="home" options={{ title: copy.app.name, headerBackVisible: false }} />
      <Stack.Screen name="scan" options={{ title: copy.navigation.scan }} />
      <Stack.Screen name="payment/confirm" options={{ title: copy.navigation.confirmPayment }} />
      <Stack.Screen name="payment/[paymentId]" options={{ title: copy.navigation.paymentResult, headerBackVisible: false }} />
    </Stack>
  </PaymentDraftProvider>;
}
