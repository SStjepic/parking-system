import copy from '@/content/sr.json';
import { useRef, useState } from 'react';
import { useRouter } from 'expo-router';
import { Text, View } from 'react-native';
import { useAuth } from '@/auth/AuthProvider';
import { Button } from '@/components/Button';
import { ErrorView } from '@/components/ErrorView';
import { Screen } from '@/components/Screen';
import { PaymentDetails } from '@/payments/PaymentDetails';
import { usePaymentDraft } from '@/payments/PaymentDraftProvider';
import { paymentsService } from '@/services';
import { errorMessage, ServiceError } from '@/services/errors';
import { ui } from '@/theme/tokens';

export default function Confirm() {
  const { session } = useAuth();
  const { draft, clear } = usePaymentDraft();
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const pending = useRef(false);
  const [uncertain, setUncertain] = useState(false);

  async function confirm() {
    if (!draft || !session || pending.current) return;
    pending.current = true;
    setBusy(true); setError(null);
    try {
      let payment;
      if (uncertain) {
        try { payment = await paymentsService.getPaymentStatus(session.accessToken, draft.preview.previewId); }
        catch (cause) {
          if (!(cause instanceof ServiceError) || cause.code !== 'NOT_FOUND') throw cause;
        }
      }
      payment ??= await paymentsService.confirmPayment(session.accessToken, draft.preview.previewId, draft.requestId);
      router.replace({ pathname: '/(authenticated)/payment/[paymentId]', params: { paymentId: payment.paymentId } });
      clear();
    } catch (cause) {
      setError(errorMessage(cause));
      setUncertain(cause instanceof ServiceError && ['NETWORK', 'SERVER_ERROR'].includes(cause.code));
    } finally { pending.current = false; setBusy(false); }
  }

  function cancel() { clear(); router.replace('/(authenticated)/home'); }
  return <Screen>
    <View style={ui.row}><Text style={ui.title}>{copy.payment.confirmTitle}</Text>
      <Text style={ui.subtitle}>{copy.payment.confirmSubtitle}</Text></View>
    {!draft ? <><ErrorView message={copy.errors.missingPayment} />
      <Button title={copy.common.home} onPress={cancel} /></> : <>
      <PaymentDetails preview={draft.preview} />
      <ErrorView message={error} />
      {uncertain && <Text style={ui.muted}>{copy.payment.uncertainInstruction}</Text>}
      <Button title={uncertain ? copy.payment.retryConfirmation : copy.payment.confirm} loading={busy} onPress={() => void confirm()} />
      <Button title={uncertain ? copy.common.home : copy.common.cancel} onPress={cancel} disabled={busy} secondary />
    </>}
  </Screen>;
}
