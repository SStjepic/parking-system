import { useState } from "react";
import BusinessAccountPanel from "./BusinessAccountPanel.jsx";
import CardIssuancePanel from "./CardIssuancePanel.jsx";
import CustomerDirectoryPanel from "./CustomerDirectoryPanel.jsx";
import EmployeeAdminPanel from "./EmployeeAdminPanel.jsx";
import PersonalAccountPanel from "./PersonalAccountPanel.jsx";
import PspAdminPanel from "./PspAdminPanel.jsx";
import { SecondaryButton } from "./EmployeeUi.jsx";

const STAFF_SECTIONS = [
  { id: "customers", label: "Klijenti" },
  { id: "personal", label: "Fizičko lice" },
  { id: "business", label: "Pravno lice" },
  { id: "cards", label: "Kartice" },
];

const ADMIN_SECTIONS = [
  { id: "employees", label: "Zaposleni" },
  { id: "psp", label: "PSP kredencijali" },
];

export default function EmployeeDashboard({ session, onLogout }) {
  const [section, setSection] = useState("personal");
  const [recentAccountId, setRecentAccountId] = useState("");
  const isAdmin = session.profile.role === "ADMIN";
  const sections = isAdmin
    ? [...STAFF_SECTIONS, ...ADMIN_SECTIONS]
    : STAFF_SECTIONS;

  function navigate(nextSection) {
    setSection(nextSection);
  }

  return (
    <div className="space-y-6">
      <section className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
        <div>
          <p className="text-xs font-semibold uppercase tracking-wide text-blue-700">
            {session.profile.role}
          </p>
          <h1 className="mt-1 text-xl font-bold text-slate-900">
            {session.profile.fullName}
          </h1>
          <p className="text-sm text-slate-600">{session.profile.email}</p>
        </div>
        <SecondaryButton type="button" onClick={onLogout}>
          Odjavi se
        </SecondaryButton>
      </section>

      <nav
        aria-label="Bankarske operacije"
        className="-mx-2 flex gap-2 overflow-x-auto px-2 py-2"
      >
        {sections.map((item) => (
          <button
            key={item.id}
            type="button"
            aria-pressed={section === item.id}
            className={`shrink-0 rounded-lg px-4 py-2 text-sm font-medium transition focus:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2 ${
              section === item.id
                ? "bg-blue-700 text-white"
                : "border border-slate-300 bg-white text-slate-700 hover:bg-slate-50"
            }`}
            onClick={() => navigate(item.id)}
          >
            {item.label}
          </button>
        ))}
      </nav>

      <section className="rounded-2xl border border-slate-200 bg-slate-50 p-4 sm:p-6">
        {section === "customers" ? (
          <CustomerDirectoryPanel token={session.token} />
        ) : null}
        {section === "personal" ? (
          <PersonalAccountPanel
            token={session.token}
            onAccountOpened={setRecentAccountId}
          />
        ) : null}
        {section === "business" ? (
          <BusinessAccountPanel token={session.token} />
        ) : null}
        {section === "cards" ? (
          <CardIssuancePanel
            token={session.token}
            initialAccountId={recentAccountId}
          />
        ) : null}
        {section === "employees" && isAdmin ? (
          <EmployeeAdminPanel token={session.token} />
        ) : null}
        {section === "psp" && isAdmin ? (
          <PspAdminPanel token={session.token} />
        ) : null}
      </section>
      <p className="text-center text-xs text-slate-500">
        Sesija se briše pri osvežavanju stranice.
      </p>
    </div>
  );
}
