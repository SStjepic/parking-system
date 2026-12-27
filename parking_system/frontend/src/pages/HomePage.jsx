import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router";
import { api } from "../api/client.js";
import { Countdown } from "../components/Countdown.jsx";
import { formatInstant } from "../format.js";

export function HomePage() {
  const [sessions, setSessions] = useState(null);
  const [error, setError] = useState(null);
  const [reload, setReload] = useState(0);
  const refetch = useCallback(() => setReload((n) => n + 1), []);

  useEffect(() => {
    let active = true;
    api("/sessions/active").then(
      (result) => {
        if (!active) return;
        setSessions(result);
        setError(null);
      },
      (e) => {
        if (active) setError(e.message);
      },
    );
    return () => {
      active = false;
    };
  }, [reload]);

  return (
    <section className="space-y-6">
      <div className="flex items-center justify-between gap-4">
        <h1 className="text-2xl font-semibold">Aktivni parking</h1>
        <Link to="/checkout" className="rounded bg-slate-900 px-3 py-2 text-sm text-white">
          Započni parking
        </Link>
      </div>

      {error && <p className="text-sm text-red-600">{error}</p>}
      {sessions === null && !error && <p className="text-slate-600">Učitavanje…</p>}
      {sessions?.length === 0 && <p className="text-slate-600">Nema aktivnog parkinga.</p>}

      <ul className="grid gap-4 sm:grid-cols-2">
        {sessions?.map((session) => (
          <li key={session.id} className="space-y-3 rounded bg-white p-4 shadow">
            <div className="flex items-baseline justify-between gap-2">
              <h2 className="font-semibold">{session.licensePlate}</h2>
              <span className="text-sm text-slate-600">{session.zoneName}</span>
            </div>
            <p className="text-3xl">
              <Countdown endTime={session.endTime} onEnd={refetch} />
            </p>
            <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
              <dt className="text-slate-600">Od</dt>
              <dd>{formatInstant(session.startTime)}</dd>
              <dt className="text-slate-600">Do</dt>
              <dd>{formatInstant(session.endTime)}</dd>
            </dl>
            <Link to={`/sessions/${session.id}`} className="text-sm underline">
              Detalji
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}
