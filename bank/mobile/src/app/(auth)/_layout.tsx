import copy from '@/content/sr.json';
import { Stack } from 'expo-router';
import { useAuth } from '@/auth/AuthProvider';
import { colors } from '@/theme/tokens';

export default function AuthLayout() {
  const { challenge } = useAuth();
  return <Stack screenOptions={{ headerStyle: { backgroundColor: colors.background },
    headerTintColor: colors.text, headerShadowVisible: false }}>
    <Stack.Protected guard={!challenge}>
      <Stack.Screen name="sign-in" options={{ title: copy.app.name }} />
    </Stack.Protected>
    <Stack.Protected guard={challenge?.phase === 'PASSWORD_CHANGE' || challenge?.phase === 'MFA_SETUP'}>
      <Stack.Screen name="complete-setup" options={{ title: copy.setup.title, headerBackVisible: false }} />
    </Stack.Protected>
    <Stack.Protected guard={challenge?.phase === 'MFA_PENDING'}>
      <Stack.Screen name="mfa-verify" options={{ title: copy.navigation.mfaVerify, headerBackVisible: false }} />
    </Stack.Protected>
  </Stack>;
}
