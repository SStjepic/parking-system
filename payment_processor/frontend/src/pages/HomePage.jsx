import { useState } from "react";
import { api } from "../api/client.js";
import { FormField } from "../components/FormField.jsx";
import { Layout } from "../components/Layout.jsx";

export function HomePage({ email, role, onLogout }) {
  const [error, setError] = useState(null);
  const [merchantName, setMerchantName] = useState("");
  const [contactEmail, setContactEmail] = useState("");
  const [taxId, setTaxId] = useState("");
  const [fieldErrors, setFieldErrors] = useState({});
  const [submitting, setSubmitting] = useState(false);
  const [notice, setNotice] = useState(null);

  async function handleLogout() {
    setError(null);
    try {
      await onLogout();
    } catch (logoutError) {
      setError(logoutError.message);
    }
  }

  async function handleMerchantSubmit(event) {
    event.preventDefault();
    setFieldErrors({});
    setNotice(null);
    setSubmitting(true);
    try {
      const response = await api("/admin/merchants", {
        method: "POST",
        body: {
          name: merchantName.trim(),
          email: contactEmail.trim(),
          taxId: taxId.trim(),
        },
      });
      setMerchantName("");
      setContactEmail("");
      setTaxId("");
      setNotice({
        type: "success",
        title: "Merchant account created",
        message: `${response.name} was created. The invitation will be sent to ${response.contactEmail}.`,
      });
    } catch (requestError) {
      setFieldErrors(requestError.errors ?? {});
      setNotice({
        type: "error",
        title: "Unable to create merchant",
        message: requestError.message ?? "Please review the details and try again.",
      });
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <Layout email={email} role={role} onLogout={handleLogout} error={error}>
      {role !== "SUPER_ADMIN" ? (
        <section className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm">
          <p className="text-sm font-semibold text-indigo-700">PSP workspace</p>
          <h1 className="mt-3 text-2xl font-semibold tracking-tight">Admin access required</h1>
          <p className="mt-2 max-w-xl text-sm leading-6 text-slate-600">
            Merchant onboarding is available to PSP super administrators only. Contact your administrator if you need access.
          </p>
        </section>
      ) : (
        <div className="space-y-8">
          <div className="flex flex-col gap-4 border-b border-slate-200 pb-7 sm:flex-row sm:items-end sm:justify-between">
            <div>
              <p className="text-sm font-semibold text-indigo-700">Administration / Merchants</p>
              <h1 className="mt-2 text-3xl font-semibold tracking-tight text-slate-950">Merchant accounts</h1>
              <p className="mt-2 max-w-2xl text-sm leading-6 text-slate-600">
                Start onboarding a business to the PSP platform by providing its name, tax ID (PIB) and a contact email.
              </p>
            </div>
            <span className="inline-flex w-fit items-center gap-2 rounded-full border border-emerald-200 bg-emerald-50 px-3 py-1.5 text-xs font-semibold text-emerald-800">
              <span className="size-1.5 rounded-full bg-emerald-500" />
              Super admin workspace
            </span>
          </div>

          <div className="grid gap-6 lg:grid-cols-[minmax(0,1.45fr)_minmax(280px,0.75fr)]">
            <form
              onSubmit={handleMerchantSubmit}
              className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm"
            >
              <div className="border-b border-slate-100 px-6 py-5 sm:px-8">
                <p className="text-xs font-semibold uppercase tracking-[0.16em] text-slate-500">New account</p>
                <h2 className="mt-1 text-lg font-semibold tracking-tight">Merchant details</h2>
                <p className="mt-1 text-sm text-slate-600">Enter the business identity and its primary contact.</p>
              </div>
              <div className="space-y-5 px-6 py-6 sm:px-8">
                <FormField
                  label="Merchant name"
                  type="text"
                  autoComplete="organization"
                  placeholder="e.g. Parking System"
                  value={merchantName}
                  onChange={(event) => setMerchantName(event.target.value)}
                  error={fieldErrors.name}
                  maxLength={150}
                  required
                />
                <FormField
                  label="Contact email"
                  type="email"
                  autoComplete="email"
                  placeholder="name@company.com"
                  value={contactEmail}
                  onChange={(event) => setContactEmail(event.target.value)}
                  error={fieldErrors.email}
                  maxLength={254}
                  required
                />
                <FormField
                  label="Tax ID (PIB)"
                  type="text"
                  inputMode="numeric"
                  autoComplete="off"
                  placeholder="9 digits"
                  value={taxId}
                  onChange={(event) => setTaxId(event.target.value)}
                  error={fieldErrors.taxId}
                  pattern="\d{9}"
                  title="PIB must have 9 digits"
                  maxLength={9}
                  required
                />
              </div>
              <div className="flex flex-col gap-4 border-t border-slate-100 bg-slate-50/70 px-6 py-5 sm:flex-row sm:items-center sm:justify-between sm:px-8">
                <p className="max-w-sm text-xs leading-5 text-slate-500">
                  The contact email will be used for merchant onboarding communication.
                </p>
                <button
                  type="submit"
                  disabled={submitting}
                  className="inline-flex items-center justify-center gap-2 rounded-lg bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white shadow-sm transition hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600 disabled:cursor-not-allowed disabled:opacity-60"
                >
                  {submitting ? "Submitting…" : "Create merchant"}
                  {!submitting && <span aria-hidden="true">→</span>}
                </button>
              </div>
            </form>

            <aside className="space-y-5">
              <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
                <div className="flex size-10 items-center justify-center rounded-xl bg-indigo-50 text-indigo-700" aria-hidden="true">
                  <svg viewBox="0 0 24 24" fill="none" className="size-5" stroke="currentColor" strokeWidth="1.8">
                    <path d="M12 3 4.5 6v5.3c0 4.6 3.2 7.7 7.5 9.7 4.3-2 7.5-5.1 7.5-9.7V6L12 3Z" />
                    <path d="m9 12 2 2 4-4" />
                  </svg>
                </div>
                <h2 className="mt-4 font-semibold">Protected administration</h2>
                <p className="mt-2 text-sm leading-6 text-slate-600">
                  Merchant onboarding tools are restricted to authenticated PSP super administrators.
                </p>
              </section>
              <section className="rounded-2xl border border-indigo-100 bg-indigo-50/70 p-6">
                <p className="text-xs font-semibold uppercase tracking-[0.16em] text-indigo-700">Before submitting</p>
                <ul className="mt-4 space-y-3 text-sm leading-5 text-slate-700">
                  <li className="flex gap-3">
                    <span className="flex size-5 shrink-0 items-center justify-center rounded-full bg-white text-xs font-semibold text-indigo-700">1</span>
                    Confirm the merchant name is recognizable to your operations team.
                  </li>
                  <li className="flex gap-3">
                    <span className="flex size-5 shrink-0 items-center justify-center rounded-full bg-white text-xs font-semibold text-indigo-700">2</span>
                    Use a monitored address for the primary business contact.
                  </li>
                </ul>
              </section>
            </aside>
          </div>
        </div>
      )}
      {notice && <NoticeModal notice={notice} onClose={() => setNotice(null)} />}
    </Layout>
  );
}

function NoticeModal({ notice, onClose }) {
  const isSuccess = notice.type === "success";
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/40 p-4 backdrop-blur-[2px]">
      <section
        role="alertdialog"
        aria-modal="true"
        aria-labelledby="merchant-notice-title"
        aria-describedby="merchant-notice-message"
        className="w-full max-w-md rounded-2xl bg-white p-6 shadow-2xl shadow-slate-950/20 sm:p-7"
      >
        <div className={`flex size-11 items-center justify-center rounded-full text-lg font-semibold ${isSuccess ? "bg-emerald-100 text-emerald-700" : "bg-rose-100 text-rose-700"}`} aria-hidden="true">
          {isSuccess ? "✓" : "!"}
        </div>
        <h2 id="merchant-notice-title" className="mt-4 text-lg font-semibold tracking-tight">
          {notice.title}
        </h2>
        <p id="merchant-notice-message" className="mt-2 text-sm leading-6 text-slate-600">
          {notice.message}
        </p>
        <button
          type="button"
          onClick={onClose}
          className="mt-6 w-full rounded-lg bg-slate-900 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-slate-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-900"
        >
          Dismiss
        </button>
      </section>
    </div>
  );
}
