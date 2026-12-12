import { useCallback, useRef, useState } from 'react';
import { useFocusEffect, useRouter } from 'expo-router';
import { useAuth } from '@/auth/AuthProvider';
import { paymentsService } from '@/services';
import { errorMessage } from '@/services/errors';
import { usePaymentDraft } from './PaymentDraftProvider';

export function usePaymentPreview() {
  const { session } = useAuth();
  const { setPreview } = usePaymentDraft();
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const pending = useRef(false);
  const focused = useRef(false);
  const generation = useRef(0);
  useFocusEffect(useCallback(() => {
    generation.current++;
    focused.current = true;
    pending.current = false;
    setBusy(false);
    return () => { focused.current = false; generation.current++; };
  }, []));

  async function previewQr(rawQr: string) {
    if (pending.current || !session) return;
    pending.current = true;
    const current = generation.current;
    setBusy(true); setError(null);
    try {
      const preview = await paymentsService.previewQrPayment(session.accessToken, rawQr);
      if (!focused.current || current !== generation.current) return;
      setPreview(preview);
      router.push('/(authenticated)/payment/confirm');
    } catch (cause) {
      if (focused.current && current === generation.current) setError(errorMessage(cause));
    } finally {
      if (current === generation.current) {
        pending.current = false;
        if (focused.current) setBusy(false);
      }
    }
  }
  return { busy, error, setError, previewQr };
}
