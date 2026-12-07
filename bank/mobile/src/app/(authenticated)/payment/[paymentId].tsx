import copy from '@/content/en.json';
import { useCallback, useEffect, useState } from 'react';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { Text, View } from 'react-native';
import { useAuth } from '@/auth/AuthProvider';
import { Button } from '@/components/Button';
import { ErrorView } from '@/components/ErrorView';
import { LoadingView } from '@/components/LoadingView';
import { Screen } from '@/components/Screen';
import { PaymentDetails } from '@/payments/PaymentDetails';
import { paymentsService } from '@/services';
import type { Payment } from '@/services/contracts';
import { errorMessage } from '@/services/errors';
import { colors, ui } from '@/theme/tokens';

export default function PaymentResult() {
  const { paymentId } = useLocalSearchParams<{ paymentId: string }>();
  const { session } = useAuth();
  const router = useRouter();
  const [payment, setPayment] = useState<Payment | null>(null);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!session) return;
    setBusy(true); setError(null);
    try { setPayment(await paymentsService.getPaymentStatus(session.accessToken, paymentId)); }
    catch (cause) { setError(errorMessage(cause)); }
    finally { setBusy(false); }
  }, [paymentId, session]);
  useEffect(() => {
    let active = true;
    if (!session) return;
    void paymentsService.getPaymentStatus(session.accessToken, paymentId)
      .then((next) => { if (active) { setPayment(next); setBusy(false); } })
      .catch((cause: unknown) => { if (active) { setError(errorMessage(cause)); setBusy(false); } });
    return () => { active = false; };
  }, [paymentId, session]);

  const title = payment?.status === 'SUCCESS' ? copy.payment.successTitle
    : payment?.status === 'FAILED' ? copy.payment.failedTitle : copy.payment.pendingTitle;
  const statusColor = payment?.status === 'SUCCESS' ? colors.success
    : payment?.status === 'FAILED' ? colors.danger : colors.warning;

  return <Screen>
    <View style={ui.row}><Text style={[ui.title, { color: statusColor }]}>{title}</Text>
      {payment && <Text style={ui.subtitle}>{payment.message}</Text>}</View>
    {busy && <LoadingView message={copy.payment.loadingStatus} />}
    <ErrorView message={error} onRetry={() => void load()} />
    {payment && <><PaymentDetails preview={payment} />
      <Text selectable style={ui.muted}>{copy.payment.transaction}: {payment.paymentId}</Text></>}
    {payment?.status === 'PENDING' && <Button title={copy.payment.checkStatus} loading={busy} onPress={() => void load()} />}
    <Button title={copy.common.home} secondary onPress={() => router.replace('/(authenticated)/home')} />
  </Screen>;
}
