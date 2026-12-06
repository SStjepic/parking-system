import { useCardPayment } from "../hooks/useCardPayment.js";
import { useCountdown } from "../hooks/useCountdown.js";
import { formatMoney } from "../lib/format.js";
import { messageForError, messages } from "../lib/messages.js";
import CardForm from "./CardForm.jsx";
import Countdown from "./Countdown.jsx";
import PaymentResult from "./PaymentResult.jsx";
import StatusMessage from "./StatusMessage.jsx";
import Summary from "./Summary.jsx";

export default function PaymentFlow({ paymentId, form }) {
  const remaining = useCountdown(form.expiresAt);
  const payment = useCardPayment(paymentId);

  if (payment.status === "done") {
    return <PaymentResult result={payment.result} />;
  }
  if (payment.status === "error") {
    const message = messageForError(payment.kind);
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

  if (remaining <= 0 && payment.status !== "submitting") {
    return (
      <StatusMessage
        title={messages.gone.title}
        text={messages.gone.text}
        tone="error"
        live="alert"
        autoFocus
      />
    );
  }

  return (
    <div className="space-y-4">
      <Summary form={form} />
      <Countdown remaining={remaining} />
      <CardForm
        acceptedBrands={form.acceptedBrands}
        amountText={formatMoney(form.amount, form.currency)}
        submitting={payment.status === "submitting"}
        fieldErrors={payment.fieldErrors}
        notice={payment.notice}
        onSubmit={payment.submit}
      />
    </div>
  );
}
