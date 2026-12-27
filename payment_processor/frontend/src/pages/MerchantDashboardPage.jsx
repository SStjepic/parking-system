import { useState } from "react";
import { Layout } from "../components/Layout.jsx";
import { IntegrationSection } from "../components/IntegrationSection.jsx";
import { PaymentMethodsSection } from "../components/PaymentMethodsSection.jsx";

export function MerchantDashboardPage({ email, role, onLogout }) {
  const [error, setError] = useState(null);
  const [activeTab, setActiveTab] = useState("overview");
  const [integrationVisited, setIntegrationVisited] = useState(false);
  const navigation = [
    { id: "overview", label: "Overview" },
    { id: "integration", label: "Integration" },
  ];

  function selectTab(tab) {
    setActiveTab(tab);
    if (tab === "integration") setIntegrationVisited(true);
  }

  async function handleLogout() {
    setError(null);
    try {
      await onLogout();
    } catch (logoutError) {
      setError(logoutError.message);
    }
  }

  return (
    <Layout
      email={email}
      role={role}
      onLogout={handleLogout}
      error={error}
      navigation={navigation}
      activeNavigation={activeTab}
      onNavigationChange={selectTab}
    >
      {activeTab === "overview" && (
        <div className="space-y-8">
          <div className="flex flex-col gap-4 border-b border-slate-200 pb-7 sm:flex-row sm:items-end sm:justify-between">
            <div>
              <p className="text-sm font-semibold text-indigo-700">Merchant workspace</p>
              <h1 className="mt-2 text-3xl font-semibold tracking-tight text-slate-950">Overview</h1>
              <p className="mt-2 max-w-2xl text-sm leading-6 text-slate-600">
                Manage your payment options and review activity from one place.
              </p>
            </div>
            <span className="inline-flex w-fit items-center gap-2 rounded-full border border-indigo-200 bg-indigo-50 px-3 py-1.5 text-xs font-semibold text-indigo-800">
              <span className="size-1.5 rounded-full bg-indigo-500" />
              Merchant account
            </span>
          </div>

          <section className="grid gap-4 md:grid-cols-2" aria-label="Merchant account summary">
            <SummaryCard label="Merchant account" value={email} detail="Signed-in account" />
            <SummaryCard label="Payment activity" value="—" detail="Transaction history API not available yet" />
          </section>

          <PaymentMethodsSection />

          <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
            <div className="border-b border-slate-100 px-6 py-5 sm:px-8">
              <h2 className="text-lg font-semibold tracking-tight">Recent payments</h2>
              <p className="mt-1 text-sm text-slate-600">Payment references, amounts, statuses and timestamps will appear here.</p>
            </div>
            <div className="grid grid-cols-4 gap-3 border-b border-slate-100 bg-slate-50 px-6 py-3 text-xs font-semibold uppercase tracking-wide text-slate-500 sm:px-8">
              <span>Reference</span>
              <span>Amount</span>
              <span>Status</span>
              <span>Date</span>
            </div>
            <div className="px-6 py-12 text-center sm:px-8">
              <p className="font-medium text-slate-800">Transaction data is not connected yet</p>
              <p className="mx-auto mt-2 max-w-xl text-sm leading-6 text-slate-500">
                The PSP does not expose a merchant transaction-history endpoint yet, so this page does not display sample or unverified payment data.
              </p>
            </div>
          </section>

          <article className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
            <p className="text-xs font-semibold uppercase tracking-[0.16em] text-slate-500">Account</p>
            <h2 className="mt-3 font-semibold">Merchant profile</h2>
            <p className="mt-2 text-sm leading-6 text-slate-600">
              This session confirms your email and merchant role. Merchant name and account status are not included in the current profile API.
            </p>
          </article>
        </div>
      )}
      {integrationVisited && (
        <div className={activeTab === "integration" ? "space-y-8" : "hidden"}>
          <IntegrationSection />
        </div>
      )}
    </Layout>
  );
}

function SummaryCard({ label, value, detail }) {
  return (
    <article className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
      <p className="text-sm font-medium text-slate-500">{label}</p>
      <p className="mt-3 truncate text-lg font-semibold text-slate-950">{value}</p>
      <p className="mt-1 text-xs leading-5 text-slate-500">{detail}</p>
    </article>
  );
}