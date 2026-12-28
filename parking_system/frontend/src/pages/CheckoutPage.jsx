import { useEffect, useState } from "react";
import { Link } from "react-router";
import { api } from "../api/client.js";
import { formatHourCount, formatMoney, formatTime } from "../format.js";

const SELECT_CLASS = "mt-1 block w-full rounded border border-slate-300 bg-white px-3 py-2";

// Shown when checkout returns no paymentUrl: the order already left the "waiting for the PSP" state.
function outcome(orderStatus) {
  if (orderStatus === "PAID") return { text: "Ovaj parking je već plaćen.", home: true };
  if (orderStatus === "PENDING_PAYMENT") return { text: "Plaćanje se obrađuje. Proverite ponovo uskoro." };
  return { text: "Ovaj pokušaj plaćanja je završen. Počnite ispočetka da biste pokušali ponovo.", startOver: true };
}

export function CheckoutPage() {
  const [zones, setZones] = useState(null);
  const [vehicles, setVehicles] = useState(null);
  const [loadError, setLoadError] = useState(null);
  const [selection, setSelection] = useState({ zoneId: null, vehicleId: null, hours: null });
  // ADR 0009: one key per checkout attempt. Repeating a request with it never creates a second order.
  const [idempotencyKey, setIdempotencyKey] = useState(() => crypto.randomUUID());
  const [quote, setQuote] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [notice, setNotice] = useState(null);

  useEffect(() => {
    Promise.all([api("/zones"), api("/vehicles")]).then(
      ([zoneList, vehicleList]) => {
        setZones(zoneList);
        setVehicles(vehicleList);
      },
      (error) => setLoadError(error.message),
    );
  }, []);

  const zone = zones?.find((z) => z.id === selection.zoneId) ?? zones?.[0];
  const vehicleId = selection.vehicleId ?? vehicles?.[0]?.id;
  const hours = selection.hours ?? (zone ? zone.minDurationMin / 60 : null);
  const quoteFor = zone ? `${zone.id}:${hours}` : null;
  const currentQuote = quote?.forKey === quoteFor ? quote : null;
  const zoneId = zone?.id;

  useEffect(() => {
    if (!zoneId) return undefined;
    const forKey = `${zoneId}:${hours}`;
    let current = true;
    api("/quotes", { method: "POST", body: { zoneId, durationMin: hours * 60 } }).then(
      (result) => current && setQuote({ forKey, price: result.price, tariffId: result.tariffId }),
      (error) => current && setQuote({ forKey, error: error.message }),
    );
    return () => {
      current = false;
    };
  }, [zoneId, hours]);

  function change(field, value) {
    setSelection((previous) => ({ ...previous, [field]: value, ...(field === "zoneId" ? { hours: null } : {}) }));
    setIdempotencyKey(crypto.randomUUID());
    setNotice(null);
  }

  function startOver() {
    setIdempotencyKey(crypto.randomUUID());
    setNotice(null);
  }

  async function pay() {
    setSubmitting(true);
    setNotice(null);
    try {
      const result = await api("/sessions", {
        method: "POST",
        body: {
          zoneId,
          vehicleId,
          durationMin: hours * 60,
          expectedPrice: currentQuote.price,
          idempotencyKey,
        },
      });
      if (result.paymentUrl) {
        window.location.assign(result.paymentUrl);
        return; // Keep the button disabled while the browser leaves.
      }
      setNotice(outcome(result.orderStatus));
    } catch (error) {
      if (error.status === 409 && error.body?.price) {
        // Nothing was created, so the same key is reused when the user confirms the new price.
        setQuote({ ...currentQuote, price: error.body.price });
        setNotice({ text: `Cena je promenjena na ${formatMoney(error.body.price)}. Proverite je i ponovo platite.` });
      } else if (error.status === 409 && error.message === "This vehicle already has an active parking session") {
        setNotice({
          text: "Ovo vozilo već ima aktivan parking. Otvorite njegove detalje da biste ga produžili.",
          home: true,
          activeSession: true,
        });
      } else if (error.status === 503) {
        setNotice({ text: "Servis za plaćanje nije dostupan, pokušajte ponovo." });
      } else if ([400, 404, 409].includes(error.status)) {
        setNotice({ text: error.message });
      } else {
        setNotice({ text: "Nešto nije u redu. Pokušajte ponovo." });
      }
    }
    setSubmitting(false);
  }

  if (loadError) return <p className="text-sm text-red-600">{loadError}</p>;
  if (zones === null || vehicles === null) return <p className="text-slate-600">Učitavanje…</p>;
  if (zones.length === 0) return <p className="text-slate-600">Nema dostupnih zona.</p>;

  const tariff = zone?.tariffs.find((t) => t.id === currentQuote?.tariffId);
  const hourOptions = [];
  for (let h = zone.minDurationMin / 60; h <= zone.maxDurationMin / 60; h++) hourOptions.push(h);
  const canPay = vehicleId && currentQuote?.price && !submitting && !notice?.startOver && !notice?.home;

  return (
    <section className="max-w-lg space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">Parkiranje</h1>
        <p className="mt-1 text-sm text-slate-600">Parking počinje kada se plaćanje potvrdi.</p>
      </div>

      {vehicles.length === 0 ? (
        <p className="text-slate-600">
          Prvo morate dodati vozilo.{" "}
          <Link to="/vehicles" className="underline">
            Dodaj vozilo
          </Link>
        </p>
      ) : (
        <div className="space-y-4 rounded bg-white p-4 shadow">
          <label className="block text-sm">
            Zona
            <select className={SELECT_CLASS} value={zoneId} onChange={(e) => change("zoneId", e.target.value)}>
              {zones.map((z) => (
                <option key={z.id} value={z.id}>
                  {z.name} ({z.type === "LOCATION" ? "lokacija" : "zona"})
                </option>
              ))}
            </select>
          </label>
          <label className="block text-sm">
            Vozilo
            <select className={SELECT_CLASS} value={vehicleId} onChange={(e) => change("vehicleId", e.target.value)}>
              {vehicles.map((v) => (
                <option key={v.id} value={v.id}>
                  {v.licensePlate}
                  {v.name ? ` – ${v.name}` : ""}
                </option>
              ))}
            </select>
          </label>
          <label className="block text-sm">
            Trajanje
            <select
              className={SELECT_CLASS}
              value={hours}
              onChange={(e) => change("hours", Number(e.target.value))}
            >
              {hourOptions.map((h) => (
                <option key={h} value={h}>
                  {formatHourCount(h)}
                </option>
              ))}
            </select>
          </label>

          <div className="text-sm" aria-live="polite">
            {!currentQuote && <p className="text-slate-600">Računanje cene…</p>}
            {currentQuote?.error && <p className="text-red-600">{currentQuote.error}</p>}
            {currentQuote?.price && (
              <p>
                Cena: <span className="text-lg font-semibold">{formatMoney(currentQuote.price)}</span>
                {tariff && (
                  <span className="block text-slate-600">
                    Tarifa {formatTime(tariff.timeFrom)}–{formatTime(tariff.timeTo)},{" "}
                    {formatMoney(tariff.pricePerHour)} po satu, za ceo boravak
                  </span>
                )}
              </p>
            )}
          </div>

          {notice && (
            <div className="space-y-2 text-sm text-slate-800" role="status">
              <p>{notice.text}</p>
              {notice.home && (
                <Link to="/" className="underline">
                  {notice.activeSession ? "Prikaži aktivni parking" : "Nazad na početnu"}
                </Link>
              )}
              {notice.startOver && (
                <button
                  type="button"
                  onClick={startOver}
                  className="rounded border border-slate-300 px-3 py-1 hover:bg-slate-100"
                >
                  Počni ispočetka
                </button>
              )}
            </div>
          )}

          {!notice?.activeSession && (
            <button
              type="button"
              onClick={pay}
              disabled={!canPay}
              className="rounded bg-slate-900 px-3 py-2 text-white disabled:opacity-50"
            >
              {submitting ? "Pokretanje plaćanja…" : "Plati"}
            </button>
          )}
        </div>
      )}
    </section>
  );
}
