import PaymentFlow from "../components/PaymentFlow.jsx";
import QrPaymentFlow from "../components/QrPaymentFlow.jsx";
import StatusMessage from "../components/StatusMessage.jsx";
import { usePaymentForm } from "../hooks/usePaymentForm.js";
import { messageForError, messages } from "../lib/messages.js";

export default function PaymentPage({ paymentId }) {
  const state = usePaymentForm(paymentId);

  if (state.status === "loading") {
    return <StatusMessage title={messages.loading} />;
  }
  if (state.status === "error") {
    const message = messageForError(state.kind);
    return (
      <StatusMessage
        title={message.title}
        text={message.text}
        tone="error"
        live="alert"
        autoFocus
      />
    );
  }
  return state.form.method === 'QR'
    ? <QrPaymentFlow paymentId={paymentId} form={state.form} />
    : <PaymentFlow paymentId={paymentId} form={state.form} />;
}
