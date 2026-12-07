import copy from '@/content/en.json';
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
    <Stack.Protected guard={challenge?.nextStep === 'MFA_SETUP'}>
      <Stack.Screen name="mfa-setup" options={{ title: copy.navigation.mfaSetup, headerBackVisible: false }} />
    </Stack.Protected>
    <Stack.Protected guard={challenge?.nextStep === 'MFA_VERIFY'}>
      <Stack.Screen name="mfa-verify" options={{ title: copy.navigation.mfaVerify, headerBackVisible: false }} />
    </Stack.Protected>
  </Stack>;
}
