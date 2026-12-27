import { formatInstant, formatMoney, orderStatusLabel, orderTypeLabel } from "../format.js";

export function PaymentsTable({ payments, showSession = true }) {
  return (
    <div className="overflow-x-auto rounded bg-white shadow">
      <table className="w-full text-sm">
        <thead>
          <tr className="text-left text-slate-600">
            <th className="px-3 py-2 font-normal">Kreirano</th>
            {showSession && <th className="px-3 py-2 font-normal">Parking</th>}
            <th className="px-3 py-2 font-normal">Tip</th>
            <th className="px-3 py-2 text-right font-normal">Iznos</th>
            <th className="px-3 py-2 font-normal">Status</th>
            <th className="px-3 py-2 font-normal">ID transakcije</th>
          </tr>
        </thead>
        <tbody>
          {payments.map((payment) => (
            <tr key={payment.merchantOrderId} className="border-t border-slate-100">
              <td className="px-3 py-2 whitespace-nowrap">{formatInstant(payment.createdAt)}</td>
              {showSession && (
                <td className="px-3 py-2">
                  {payment.zoneName}, {payment.licensePlate}
                </td>
              )}
              <td className="px-3 py-2">{orderTypeLabel(payment.type)}</td>
              <td className="px-3 py-2 text-right whitespace-nowrap">{formatMoney(payment.amount)}</td>
              <td className="px-3 py-2">{orderStatusLabel(payment.status)}</td>
              <td className="px-3 py-2 font-mono text-xs break-all">{payment.pspTransactionId ?? "—"}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
