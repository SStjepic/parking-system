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
  if (PENDING.includes(status)) return "Plaćanje se obrađuje…";
  if (status === "PAID" && session.status === "ACTIVE") return `Parking je aktivan do ${formatInstant(session.endTime)}.`;
  if (status === "PAID") return "Plaćeno, ali je plaćeno vreme već isteklo.";
  if (status === "FAILED") return "Plaćanje nije uspelo.";
  if (status === "CANCELLED") return "Plaćanje nije završeno.";
  return "Plaćanje je primljeno, ali nije moglo biti iskorišćeno; novac će biti vraćen.";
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
        setError([400, 404].includes(e.status) ? "Plaćanje nije pronađeno." : "Učitavanje plaćanja nije uspelo. Osvežite stranicu da biste pokušali ponovo.");
      }
    }

    load();
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [merchantOrderId]);

  let body;
  if (!merchantOrderId) body = <p className="text-slate-600">Nepoznato plaćanje.</p>;
  else if (error) body = <p className="text-red-600">{error}</p>;
  else if (!order) body = <p className="text-slate-600">Učitavanje…</p>;
  else {
    const { session } = order;
    body = (
      <div className="space-y-3 rounded bg-white p-4 shadow" aria-live="polite">
        <p className="text-lg font-semibold">
          {gaveUp ? "Plaćanje se još obrađuje. Proverite svoja parkiranja kasnije." : describe(order)}
        </p>
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
          <dt className="text-slate-600">Zona</dt>
          <dd>{session.zoneName}</dd>
          <dt className="text-slate-600">Vozilo</dt>
          <dd>{session.licensePlate}</dd>
          <dt className="text-slate-600">Iznos</dt>
          <dd>{formatMoney(order.amount)}</dd>
          {session.startTime && (
            <>
              <dt className="text-slate-600">Od</dt>
              <dd>{formatInstant(session.startTime)}</dd>
              <dt className="text-slate-600">Do</dt>
              <dd>{formatInstant(session.endTime)}</dd>
            </>
          )}
        </dl>
      </div>
    );
  }

  return (
    <section className="max-w-lg space-y-6">
      <h1 className="text-2xl font-semibold">Plaćanje</h1>
      {body}
      <div className="flex gap-4 text-sm">
        <Link to="/" className="underline">
          Početna
        </Link>
        <Link to="/checkout" className="underline">
          Parkiraj ponovo
        </Link>
      </div>
    </section>
  );
}
