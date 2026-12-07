import { Redirect } from 'expo-router';
import { useAuth } from '@/auth/AuthProvider';

export default function Index() {
  const { session, challenge } = useAuth();
  if (session) return <Redirect href="/(authenticated)/home" />;
  if (challenge) return <Redirect href={challenge.nextStep === 'MFA_SETUP' ? '/(auth)/mfa-setup' : '/(auth)/mfa-verify'} />;
  return <Redirect href="/(auth)/sign-in" />;
}
