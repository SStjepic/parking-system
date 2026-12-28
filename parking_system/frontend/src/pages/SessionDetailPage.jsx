import { useCallback, useEffect, useState } from "react";
import { Link, useParams } from "react-router";
import { api } from "../api/client.js";
import { Countdown } from "../components/Countdown.jsx";
import { PaymentsTable } from "../components/PaymentsTable.jsx";
import { formatHourCount, formatInstant, formatMoney, orderStatusLabel, sessionStatusLabel } from "../format.js";

const SELECT_CLASS = "mt-1 block w-full rounded border border-slate-300 bg-white px-3 py-2";

export function SessionDetailPage() {
  const { id } = useParams();
  const [session, setSession] = useState(null);
  const [zones, setZones] = useState(null);
  const [error, setError] = useState(null);
  const [reload, setReload] = useState(0);
  const [extensionDuration, setExtensionDuration] = useState(null);
  const [extensionQuote, setExtensionQuote] = useState(null);
  const [extensionNoticeState, setExtensionNoticeState] = useState(null);
  const [submittingExtension, setSubmittingExtension] = useState(false);
  const [extensionIdempotency, setExtensionIdempotency] = useState(() => ({ sessionId: id, key: crypto.randomUUID() }));
  const refetch = useCallback(() => setReload((n) => n + 1), []);

  useEffect(() => {
    let active = true;
    Promise.all([api(`/sessions/${encodeURIComponent(id)}`), api("/zones")]).then(
      ([result, zoneList]) => {
        if (!active) return;
        setSession(result);
        setZones(zoneList);
        setError(null);
      },
      (e) => {
        if (active) setError([400, 404].includes(e.status) ? "Parking nije pronađen." : e.message);
      },
    );
    return () => {
      active = false;
    };
  }, [id, reload]);

  const zone = session && zones?.find((item) => item.name === session.zoneName);
  const paidExtensions = session?.orders.filter((order) => order.type === "EXTENSION" && order.status === "PAID").length ?? 0;
  const hasPendingExtension = session?.orders.some(
    (order) => order.type === "EXTENSION" && ["CREATED", "PENDING_PAYMENT", "REFUND_PENDING"].includes(order.status),
  );
  const extensionDurationMin = zone && extensionDuration >= zone.minDurationMin && extensionDuration <= zone.maxDurationMin
    ? extensionDuration
    : zone?.minDurationMin;
  const extensionQuoteFor = zone && session ? `${session.id}:${session.endTime}:${zone.id}:${extensionDurationMin}` : null;
  const currentExtensionQuote = extensionQuote?.forKey === extensionQuoteFor ? extensionQuote : null;
  const extensionNotice = extensionNoticeState?.sessionId === id ? extensionNoticeState.message : null;
  const idempotencyKey = extensionIdempotency.sessionId === id ? extensionIdempotency.key : null;
  const canExtend = session?.status === "ACTIVE"
    && zone?.extensionAllowed
    && !hasPendingExtension
    && paidExtensions < zone.maxExtensions;

  useEffect(() => {
    if (!canExtend || !extensionDurationMin) return undefined;
    let active = true;
    api(`/sessions/${encodeURIComponent(id)}/extension-quotes`, {
      method: "POST",
      body: { durationMin: extensionDurationMin },
    }).then(
      (result) => active && setExtensionQuote({ forKey: extensionQuoteFor, price: result.price }),
      (quoteError) => active && setExtensionQuote({ forKey: extensionQuoteFor, error: quoteError.message }),
    );
    return () => {
      active = false;
    };
  }, [canExtend, extensionDurationMin, extensionQuoteFor, id]);

  function changeExtensionDuration(event) {
    setExtensionDuration(Number(event.target.value));
    setExtensionQuote(null);
    setExtensionNoticeState(null);
    setExtensionIdempotency({ sessionId: id, key: crypto.randomUUID() });
  }

  function showExtensionNotice(message) {
    setExtensionNoticeState({ sessionId: id, message });
  }

  async function extendSession() {
    if (!currentExtensionQuote?.price) return;
    const requestKey = idempotencyKey ?? crypto.randomUUID();
    if (!idempotencyKey) setExtensionIdempotency({ sessionId: id, key: requestKey });
    setSubmittingExtension(true);
    setExtensionNoticeState(null);
    try {
      const result = await api(`/sessions/${encodeURIComponent(id)}/extensions`, {
        method: "POST",
        body: {
          durationMin: extensionDurationMin,
          expectedPrice: currentExtensionQuote.price,
          idempotencyKey: requestKey,
        },
      });
      if (result.paymentUrl) {
        window.location.assign(result.paymentUrl);
        return;
      }
      showExtensionNotice(`Status produženja: ${orderStatusLabel(result.orderStatus)}.`);
      if (result.orderStatus !== "PENDING_PAYMENT") {
        setExtensionIdempotency({ sessionId: id, key: crypto.randomUUID() });
      }
      refetch();
    } catch (requestError) {
      if (requestError.status === 409 && requestError.body?.price) {
        setExtensionQuote({ forKey: extensionQuoteFor, price: requestError.body.price });
        showExtensionNotice(`Cena se promenila na ${formatMoney(requestError.body.price)}. Proverite je i ponovo pokušajte.`);
      } else if (requestError.status === 503) {
        showExtensionNotice("Servis za plaćanje nije dostupan. Pokušajte ponovo.");
      } else if ([400, 404, 409].includes(requestError.status)) {
        showExtensionNotice(requestError.message);
        refetch();
      } else {
        showExtensionNotice("Nešto nije u redu. Pokušajte ponovo.");
      }
    } finally {
      setSubmittingExtension(false);
    }
  }

  let body;
  if (error) body = <p className="text-red-600">{error}</p>;
  else if (!session) body = <p className="text-slate-600">Učitavanje…</p>;
  else {
    body = (
      <>
        <div className="space-y-3 rounded bg-white p-4 shadow">
          {session.status === "ACTIVE" && (
            <p className="text-3xl">
              <Countdown endTime={session.endTime} onEnd={refetch} />
            </p>
          )}
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
            <dt className="text-slate-600">Status</dt>
            <dd>{sessionStatusLabel(session.status)}</dd>
            <dt className="text-slate-600">Zona</dt>
            <dd>
              {session.zoneName}
              {session.zoneAddress && <span className="text-slate-600">, {session.zoneAddress}</span>}
            </dd>
            <dt className="text-slate-600">Vozilo</dt>
            <dd>{session.licensePlate}</dd>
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
        <div className="space-y-3 rounded bg-white p-4 shadow">
          <h2 className="text-lg font-semibold">Produženje parkinga</h2>
          {session.status !== "ACTIVE" && <p className="text-sm text-slate-600">Produženje je dostupno samo dok je parking aktivan.</p>}
          {session.status === "ACTIVE" && !zone && <p className="text-sm text-slate-600">Podaci o zoni trenutno nisu dostupni.</p>}
          {session.status === "ACTIVE" && zone && !zone.extensionAllowed && (
            <p className="text-sm text-slate-600">Produženje nije dozvoljeno u ovoj zoni.</p>
          )}
          {session.status === "ACTIVE" && zone?.extensionAllowed && hasPendingExtension && (
            <p className="text-sm text-slate-600">Već postoji produženje koje čeka konačan ishod plaćanja.</p>
          )}
          {session.status === "ACTIVE" && zone?.extensionAllowed && !hasPendingExtension && paidExtensions >= zone.maxExtensions && (
            <p className="text-sm text-slate-600">Dostignut je najveći dozvoljeni broj produženja.</p>
          )}
          {canExtend && (
            <>
              <label className="block text-sm">
                Trajanje
                <select className={SELECT_CLASS} value={extensionDurationMin} onChange={changeExtensionDuration}>
                  {Array.from(
                    { length: (zone.maxDurationMin - zone.minDurationMin) / 60 + 1 },
                    (_, index) => zone.minDurationMin + index * 60,
                  ).map((durationMin) => (
                    <option key={durationMin} value={durationMin}>
                      {formatHourCount(durationMin / 60)}
                    </option>
                  ))}
                </select>
              </label>
              <div className="text-sm" aria-live="polite">
                {!currentExtensionQuote && <p className="text-slate-600">Računanje cene…</p>}
                {currentExtensionQuote?.error && <p className="text-red-600">{currentExtensionQuote.error}</p>}
                {currentExtensionQuote?.price && (
                  <p>Cena: <span className="text-lg font-semibold">{formatMoney(currentExtensionQuote.price)}</span></p>
                )}
              </div>
              {extensionNotice && <p className="text-sm text-slate-700" role="status">{extensionNotice}</p>}
              <button
                type="button"
                onClick={extendSession}
                disabled={!currentExtensionQuote?.price || submittingExtension}
                className="rounded bg-slate-900 px-3 py-2 text-white disabled:opacity-50"
              >
                {submittingExtension ? "Pokretanje plaćanja…" : "Produži i plati"}
              </button>
            </>
          )}
        </div>
        <div className="space-y-3">
          <h2 className="text-lg font-semibold">Plaćanja</h2>
          <PaymentsTable payments={session.orders} showSession={false} />
        </div>
      </>
    );
  }

  return (
    <section className="space-y-6">
      <h1 className="text-2xl font-semibold">Parking</h1>
      {body}
      <Link to="/history" className="inline-block text-sm underline">
        Istorija
      </Link>
    </section>
  );
}
