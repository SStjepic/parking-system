import StatusMessage from "../components/StatusMessage.jsx";
import { usePaymentForm } from "../hooks/usePaymentForm.js";
import { formatMoney, trimRate } from "../lib/format.js";
import { messageForError, messages } from "../lib/messages.js";

function Row({ label, value, strong = false }) {
  return (
    <div className="flex justify-between gap-4">
      <dt className="text-slate-500">{label}</dt>
      <dd className={strong ? "font-semibold" : ""}>{value}</dd>
    </div>
  );
}

function Summary({ form }) {
  const foreign = form.currency !== "RSD";
  return (
    <section className="rounded-lg border border-slate-200 bg-white p-5 shadow-sm">
      <h1 className="text-lg font-semibold">{messages.paymentTitle}</h1>
      <dl className="mt-4 space-y-2 text-sm">
        <Row label={messages.labels.seller} value={form.sellerName} />
        <Row
          label={messages.labels.amount}
          value={formatMoney(form.amount, form.currency)}
          strong
        />
        {foreign ? (
          <Row
            label={messages.labels.amountRsd}
            value={formatMoney(form.amountRsd, "RSD")}
          />
        ) : null}
        {foreign ? (
          <Row
            label={messages.labels.rate}
            value={`1 ${form.currency} = ${trimRate(form.exchangeRate)} RSD`}
          />
        ) : null}
      </dl>
    </section>
  );
}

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
      />
    );
  }
  return <Summary form={state.form} />;
}
