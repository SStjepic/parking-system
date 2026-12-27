import { useEffect, useState } from "react";
import { Link } from "react-router";
import { api } from "../api/client.js";
import { Pager } from "../components/Pager.jsx";
import { PaymentsTable } from "../components/PaymentsTable.jsx";
import { formatInstant } from "../format.js";

function usePage(path, page) {
  const [result, setResult] = useState({ data: null, error: null });

  useEffect(() => {
    let active = true;
    api(`${path}?page=${page}`).then(
      (data) => {
        if (active) setResult({ data, error: null });
      },
      (e) => {
        if (active) setResult({ data: null, error: e.message });
      },
    );
    return () => {
      active = false;
    };
  }, [path, page]);

  return result;
}

export function HistoryPage() {
  const [sessionPage, setSessionPage] = useState(0);
  const [paymentPage, setPaymentPage] = useState(0);
  const sessions = usePage("/sessions/history", sessionPage);
  const payments = usePage("/orders", paymentPage);

  return (
    <section className="space-y-8">
      <div>
        <h1 className="text-2xl font-semibold">Istorija</h1>
        <p className="mt-1 text-sm text-slate-600">Sva vremena su po beogradskom vremenu.</p>
      </div>

      <div className="space-y-3">
        <h2 className="text-lg font-semibold">Parking</h2>
        {sessions.error && <p className="text-sm text-red-600">{sessions.error}</p>}
        {!sessions.data && !sessions.error && <p className="text-slate-600">Učitavanje…</p>}
        {sessions.data?.items.length === 0 && <p className="text-slate-600">Nema prethodnih parkiranja.</p>}
        {sessions.data?.items.length > 0 && (
          <div className="overflow-x-auto rounded bg-white shadow">
            <table className="w-full text-sm">
              <thead>
                <tr className="text-left text-slate-600">
                  <th className="px-3 py-2 font-normal">Zona</th>
                  <th className="px-3 py-2 font-normal">Vozilo</th>
                  <th className="px-3 py-2 font-normal">Od</th>
                  <th className="px-3 py-2 font-normal">Do</th>
                  <th className="px-3 py-2" />
                </tr>
              </thead>
              <tbody>
                {sessions.data.items.map((session) => (
                  <tr key={session.id} className="border-t border-slate-100">
                    <td className="px-3 py-2">{session.zoneName}</td>
                    <td className="px-3 py-2">{session.licensePlate}</td>
                    <td className="px-3 py-2 whitespace-nowrap">{formatInstant(session.startTime)}</td>
                    <td className="px-3 py-2 whitespace-nowrap">{formatInstant(session.endTime)}</td>
                    <td className="px-3 py-2 text-right">
                      <Link to={`/sessions/${session.id}`} className="underline">
                        Detalji
                      </Link>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {sessions.data && (
          <Pager page={sessions.data.page} totalPages={sessions.data.totalPages} onChange={setSessionPage} />
        )}
      </div>

      <div className="space-y-3">
        <h2 className="text-lg font-semibold">Plaćanja</h2>
        {payments.error && <p className="text-sm text-red-600">{payments.error}</p>}
        {!payments.data && !payments.error && <p className="text-slate-600">Učitavanje…</p>}
        {payments.data?.items.length === 0 && <p className="text-slate-600">Još nema plaćanja.</p>}
        {payments.data?.items.length > 0 && <PaymentsTable payments={payments.data.items} />}
        {payments.data && (
          <Pager page={payments.data.page} totalPages={payments.data.totalPages} onChange={setPaymentPage} />
        )}
      </div>
    </section>
  );
}
