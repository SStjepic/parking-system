import copy from '@/content/sr.json';
import { Stack } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { AuthProvider, useAuth } from '@/auth/AuthProvider';
import { ErrorView } from '@/components/ErrorView';
import { LoadingView } from '@/components/LoadingView';
import { Screen } from '@/components/Screen';
import { configurationError } from '@/services';
import { colors } from '@/theme/tokens';

function Navigation() {
  const { session, loading, startupError, restore } = useAuth();
  if (configurationError) return <Screen><ErrorView message={configurationError} /></Screen>;
  if (loading) return <Screen><LoadingView message={copy.session.checking} /></Screen>;
  if (startupError) return <Screen><ErrorView message={startupError} onRetry={() => void restore()} /></Screen>;
  return <Stack screenOptions={{ headerStyle: { backgroundColor: colors.background },
    headerTintColor: colors.text, headerShadowVisible: false, contentStyle: { backgroundColor: colors.background } }}>
    <Stack.Screen name="index" options={{ headerShown: false }} />
    <Stack.Protected guard={!session}>
      <Stack.Screen name="(auth)" options={{ headerShown: false }} />
    </Stack.Protected>
    <Stack.Protected guard={!!session}>
      <Stack.Screen name="(authenticated)" options={{ headerShown: false }} />
    </Stack.Protected>
  </Stack>;
}

export default function RootLayout() {
  return <AuthProvider><StatusBar style="dark" /><Navigation /></AuthProvider>;
}
