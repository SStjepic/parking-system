import { createContext, useContext, useState, type PropsWithChildren } from 'react';
import type { PaymentPreview } from '@/services/contracts';

type Draft = { preview: PaymentPreview; requestId: string };
const DraftContext = createContext<{
  draft: Draft | null;
  setPreview: (preview: PaymentPreview) => void;
  clear: () => void;
} | null>(null);

export function PaymentDraftProvider({ children }: PropsWithChildren) {
  const [draft, setDraft] = useState<Draft | null>(null);
  function setPreview(preview: PaymentPreview) {
    // One preview keeps one request ID across retries.
    setDraft({ preview, requestId: `confirm-${preview.previewId}` });
  }
  return <DraftContext.Provider value={{ draft, setPreview, clear: () => setDraft(null) }}>{children}</DraftContext.Provider>;
}

export function usePaymentDraft() {
  const context = useContext(DraftContext);
  if (!context) throw new Error('usePaymentDraft requires PaymentDraftProvider');
  return context;
}
