import { useEffect, useState } from 'react';
import { fetchQrStatus, qrImageUrl } from '../api/bankApi.js';
import { useCountdown } from '../hooks/useCountdown.js';
import { messages } from '../lib/messages.js';
import { qrResult } from '../lib/qrPaymentState.js';
import Countdown from './Countdown.jsx';
import PaymentResult from './PaymentResult.jsx';
import Summary from './Summary.jsx';

export default function QrPaymentFlow({ paymentId, form }) {
  const remaining = useCountdown(form.expiresAt);
  const [result, setResult] = useState(null);
  const [connectionError, setConnectionError] = useState(false);
  const [imageError, setImageError] = useState(false);
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    let timer;
    async function poll() {
      try {
        const status = await fetchQrStatus(paymentId, { signal: controller.signal });
        if (controller.signal.aborted) return;
        const next = qrResult(status.status, status.redirectUrl);
        if (next) setResult(next);
        else timer = setTimeout(poll, 2000);
      } catch {
        if (!controller.signal.aborted) setConnectionError(true);
      }
    }
    void poll();
    return () => { controller.abort(); clearTimeout(timer); };
  }, [paymentId, revision]);

  if (result) return <PaymentResult result={result} />;
  return <div className="space-y-4">
    <Summary form={form} />
    <Countdown remaining={remaining} />
    <section className="rounded-2xl border border-slate-200 bg-white p-6 text-center space-y-4">
      <h2 className="text-xl font-semibold">{messages.qr.title}</h2>
      <p>{messages.qr.instruction}</p>
      {!imageError && remaining > 0 && <img key={revision} className="mx-auto w-full max-w-80"
        width="360" height="360" src={qrImageUrl(paymentId)} alt={messages.qr.imageAlt}
        onError={() => setImageError(true)} />}
      <p role="status">{messages.qr.waiting}</p>
      {(connectionError || imageError) && <div role="alert" className="space-y-3">
        <p>{messages.qr.connectionError}</p>
        <button className="rounded-lg bg-slate-900 px-4 py-2 text-white" onClick={() => {
          setConnectionError(false); setImageError(false); setRevision((value) => value + 1);
        }}>{messages.qr.retry}</button>
      </div>}
    </section>
  </div>;
}
