import { useEffect, useState } from "react";
import { api } from "../api/client.js";
import { formatDays, formatHours, formatMoney, formatTime } from "../format.js";

export function ZonesPage() {
  const [zones, setZones] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => {
    api("/zones").then(setZones, (e) => setError(e.message));
  }, []);

  return (
    <section className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">Parking zones</h1>
        <p className="mt-1 text-sm text-slate-600">All times are Belgrade time. Parking is free outside charging hours.</p>
      </div>

      {error && <p className="text-sm text-red-600">{error}</p>}
      {zones === null && !error && <p className="text-slate-600">Loading…</p>}
      {zones?.length === 0 && <p className="text-slate-600">No zones are available.</p>}

      <ul className="grid gap-4 sm:grid-cols-2">
        {zones?.map((zone) => (
          <li key={zone.id} className="space-y-3 rounded bg-white p-4 shadow">
            <div>
              <div className="flex items-baseline gap-2">
                <h2 className="font-semibold">{zone.name}</h2>
                <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700">
                  {zone.type === "LOCATION" ? "Location" : "Zone"}
                </span>
              </div>
              {zone.address && <p className="text-sm text-slate-600">{zone.address}</p>}
            </div>

            <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
              <dt className="text-slate-600">Duration</dt>
              <dd>{formatHours(zone.minDurationMin, zone.maxDurationMin)}, whole hours</dd>
              <dt className="text-slate-600">Charging</dt>
              <dd>
                {formatDays(zone.chargingDays)} {formatTime(zone.chargingFrom)}–{formatTime(zone.chargingTo)}
              </dd>
              <dt className="text-slate-600">Extensions</dt>
              <dd>
                {zone.extensionAllowed
                  ? `Up to ${zone.maxExtensions} ${zone.maxExtensions === 1 ? "time" : "times"}`
                  : "Not allowed"}
              </dd>
            </dl>

            <table className="w-full text-sm">
              <thead>
                <tr className="text-left text-slate-600">
                  <th className="font-normal">Days</th>
                  <th className="font-normal">Time</th>
                  <th className="text-right font-normal">Price per hour</th>
                </tr>
              </thead>
              <tbody>
                {zone.tariffs.map((tariff) => (
                  <tr key={tariff.id} className="border-t border-slate-100">
                    <td className="py-1">
                      {formatDays(tariff.daysOfWeek)}
                      {(tariff.validFrom || tariff.validTo) && (
                        <span className="block text-xs text-slate-500">
                          {tariff.validFrom ? `from ${tariff.validFrom} ` : ""}
                          {tariff.validTo ? `until ${tariff.validTo}` : ""}
                        </span>
                      )}
                    </td>
                    <td className="py-1">
                      {formatTime(tariff.timeFrom)}–{formatTime(tariff.timeTo)}
                    </td>
                    <td className="py-1 text-right font-medium">{formatMoney(tariff.pricePerHour)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </li>
        ))}
      </ul>
    </section>
  );
}
