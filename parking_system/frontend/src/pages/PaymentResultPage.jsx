import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router";
import { api } from "../api/client.js";
import { formatInstant, formatMoney } from "../format.js";

const POLL_MS = 2000;
const MAX_WAIT_MS = 60000;
const PENDING = ["CREATED", "PENDING_PAYMENT"];

// The PSP's redirect URL is never trusted as a status: this text comes only from the stored order.
function describe(order) {
  const { status, session } = order;
  if (PENDING.includes(status)) return "Processing your payment…";
  if (status === "PAID" && session.status === "ACTIVE") return `Parking active until ${formatInstant(session.endTime)}.`;
  if (status === "PAID") return "Paid, but the paid time already ended.";
  if (status === "FAILED") return "Payment failed.";
  if (status === "CANCELLED") return "Payment not completed.";
  return "Payment received but couldn't be used; it will be refunded.";
}

// One page for /payment/success, /failed and /error: which one the PSP chose doesn't matter.
export function PaymentResultPage() {
  const merchantOrderId = useSearchParams()[0].get("merchantOrderId");
  const [order, setOrder] = useState(null);
  const [error, setError] = useState(null);
  const [gaveUp, setGaveUp] = useState(false);

  useEffect(() => {
    if (!merchantOrderId) return undefined;
    const deadline = Date.now() + MAX_WAIT_MS;
    let timer;
    let active = true;

    async function load() {
      try {
        const result = await api(`/orders/${encodeURIComponent(merchantOrderId)}`);
        if (!active) return;
        setOrder(result);
        if (!PENDING.includes(result.status)) return;
        if (Date.now() >= deadline) setGaveUp(true);
        else timer = setTimeout(load, POLL_MS);
      } catch (e) {
        if (!active) return;
        setError([400, 404].includes(e.status) ? "Payment not found." : "Couldn't load the payment. Reload to try again.");
      }
    }

    load();
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [merchantOrderId]);

  let body;
  if (!merchantOrderId) body = <p className="text-slate-600">Unknown payment.</p>;
  else if (error) body = <p className="text-red-600">{error}</p>;
  else if (!order) body = <p className="text-slate-600">Loading…</p>;
  else {
    const { session } = order;
    body = (
      <div className="space-y-3 rounded bg-white p-4 shadow" aria-live="polite">
        <p className="text-lg font-semibold">
          {gaveUp ? "Still processing. Check your sessions later." : describe(order)}
        </p>
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
          <dt className="text-slate-600">Zone</dt>
          <dd>{session.zoneName}</dd>
          <dt className="text-slate-600">Vehicle</dt>
          <dd>{session.licensePlate}</dd>
          <dt className="text-slate-600">Amount</dt>
          <dd>{formatMoney(order.amount)}</dd>
          {session.startTime && (
            <>
              <dt className="text-slate-600">From</dt>
              <dd>{formatInstant(session.startTime)}</dd>
              <dt className="text-slate-600">Until</dt>
              <dd>{formatInstant(session.endTime)}</dd>
            </>
          )}
        </dl>
      </div>
    );
  }

  return (
    <section className="max-w-lg space-y-6">
      <h1 className="text-2xl font-semibold">Payment</h1>
      {body}
      <div className="flex gap-4 text-sm">
        <Link to="/" className="underline">
          Home
        </Link>
        <Link to="/checkout" className="underline">
          Park again
        </Link>
      </div>
    </section>
  );
}
