import { useEffect, useState } from "react";
import { fetchCustomerAccounts, fetchCustomerProfile } from "../../api/customerApi.js";
import { formatMoney } from "../../lib/format.js";
import { messages } from "../../lib/messages.js";
import { ErrorMessage, SecondaryButton } from "../employee/EmployeeUi.jsx";

const copy = messages.customer;

function AccountCard({ account, primary = false }) {
  return (
    <section
      aria-label={primary ? copy.account : account.accountNumber}
      className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm"
    >
      <div className="border-b border-slate-100 px-5 py-5 sm:px-6">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-sm font-semibold uppercase tracking-wide text-slate-600">
            {primary ? copy.account : copy.accountNumber}
          </h2>
          <span className="rounded-full bg-blue-50 px-3 py-1 text-xs font-semibold text-blue-700">
            {account.currency}
          </span>
        </div>
        <p className="mt-3 break-all font-mono text-lg font-semibold text-slate-900">
          {account.accountNumber}
        </p>
      </div>
      <dl className="grid gap-6 p-5 sm:grid-cols-2 sm:p-6">
        <div>
          <dt className="text-sm text-slate-500">{copy.balance}</dt>
          <dd className="mt-2 break-words text-xl font-semibold tabular-nums text-slate-900">
            {formatMoney(account.balance, account.currency)}
          </dd>
        </div>
        <div>
          <dt className="text-sm text-slate-500">{copy.available}</dt>
          <dd className="mt-2 break-words text-2xl font-bold tabular-nums text-blue-700">
            {formatMoney(account.availableBalance, account.currency)}
          </dd>
          {primary && <p className="mt-2 text-xs leading-5 text-slate-500">{copy.availableNote}</p>}
        </div>
      </dl>
    </section>
  );
}

export default function CustomerDashboard({ credentials, onLogout, onSessionExpired }) {
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(true);
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const expiresAt = Date.parse(credentials.expiresAt);
    function checkExpiry() {
      if (!Number.isFinite(expiresAt) || expiresAt <= Date.now()) onSessionExpired();
    }
    const timer = setTimeout(checkExpiry, Math.max(0, expiresAt - Date.now()));
    window.addEventListener("focus", checkExpiry);
    document.addEventListener("visibilitychange", checkExpiry);
    return () => {
      clearTimeout(timer);
      window.removeEventListener("focus", checkExpiry);
      document.removeEventListener("visibilitychange", checkExpiry);
    };
  }, [credentials.expiresAt, onSessionExpired]);

  useEffect(() => {
    const controller = new AbortController();
    const options = { signal: controller.signal };
    Promise.all([
      fetchCustomerProfile(credentials.token, options),
      fetchCustomerAccounts(credentials.token, options),
    ]).then(([profile, accounts]) => {
      if (controller.signal.aborted) return;
      setData({ profile, accounts: [...accounts].sort((a, b) => a.accountNumber.localeCompare(b.accountNumber)) });
      setLoading(false);
    }).catch((requestError) => {
      if (controller.signal.aborted) return;
      if (requestError.status === 401 || requestError.status === 403) {
        onSessionExpired();
        return;
      }
      setError(requestError);
      setLoading(false);
    });
    return () => controller.abort();
  }, [credentials.token, revision, onSessionExpired]);

  function refresh() {
    setData(null);
    setError(null);
    setLoading(true);
    setRevision((value) => value + 1);
  }

  const primary = data?.accounts.find((account) => account.currency === "RSD");
  const others = data?.accounts.filter((account) => account.id !== primary?.id) ?? [];
  const name = data?.profile.fullName.trim().split(/\s+/)[0];

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <section className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm sm:p-6">
        <div className="min-w-0">
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">
            {name ? copy.greeting.replace("{name}", name) : copy.title}
          </h1>
          <p className="mt-2 text-sm text-slate-600">{copy.subtitle}</p>
          {data && <p className="mt-1 break-all text-sm text-slate-500">{data.profile.fullName} · {data.profile.email}</p>}
        </div>
        <div className="flex flex-wrap gap-2">
          <SecondaryButton type="button" onClick={refresh} disabled={loading}>
            {copy.refresh}
          </SecondaryButton>
          <SecondaryButton type="button" onClick={onLogout}>{copy.logout}</SecondaryButton>
        </div>
      </section>

      {loading && <div role="status" className="rounded-2xl border border-slate-200 bg-white p-8 text-center text-sm text-slate-600">
        {copy.loading}
      </div>}
      <ErrorMessage error={error} />

      {data && <>
        {primary ? <AccountCard account={primary} primary /> : <p role="status" className="rounded-xl border border-slate-200 bg-white p-5 text-sm leading-6 text-slate-600">
          {data.accounts.length === 0 ? copy.noAccounts : copy.noRsd}
        </p>}
        {others.length > 0 && <section className="space-y-4" aria-label={primary ? copy.otherAccounts : copy.accounts}>
          <h2 className="text-lg font-semibold text-slate-900">{primary ? copy.otherAccounts : copy.accounts}</h2>
          <div className="grid gap-4 md:grid-cols-2">
            {others.map((account) => <AccountCard key={account.id} account={account} />)}
          </div>
        </section>}
        <aside className="rounded-2xl border border-blue-100 bg-blue-50 p-5 sm:p-6">
          <h2 className="font-semibold text-blue-900">{copy.paymentTitle}</h2>
          <p className="mt-2 text-sm leading-6 text-blue-900">{copy.paymentNote}</p>
        </aside>
      </>}
    </div>
  );
}
