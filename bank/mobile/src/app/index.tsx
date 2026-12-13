import { Redirect } from 'expo-router';
import { useAuth } from '@/auth/AuthProvider';

export default function Index() {
  const { session, challenge } = useAuth();
  if (session) return <Redirect href="/(authenticated)/home" />;
  if (challenge) return <Redirect href={challenge.phase === 'MFA_PENDING' ? '/(auth)/mfa-verify' : '/(auth)/complete-setup'} />;
  return <Redirect href="/(auth)/sign-in" />;
}
