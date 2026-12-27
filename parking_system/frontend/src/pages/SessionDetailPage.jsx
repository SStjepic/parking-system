import { useCallback, useEffect, useState } from "react";
import { Link, useParams } from "react-router";
import { api } from "../api/client.js";
import { Countdown } from "../components/Countdown.jsx";
import { PaymentsTable } from "../components/PaymentsTable.jsx";
import { formatInstant, sessionStatusLabel } from "../format.js";

export function SessionDetailPage() {
  const { id } = useParams();
  const [session, setSession] = useState(null);
  const [error, setError] = useState(null);
  const [reload, setReload] = useState(0);
  const refetch = useCallback(() => setReload((n) => n + 1), []);

  useEffect(() => {
    let active = true;
    api(`/sessions/${encodeURIComponent(id)}`).then(
      (result) => {
        if (!active) return;
        setSession(result);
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
