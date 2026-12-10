export default function Layout({
  children,
  employee = false,
  customer = false,
}) {
  const portal = employee || customer;
  return (
    <div className="min-h-screen bg-slate-50 text-slate-900">
      <header className="border-b border-slate-200 bg-white">
        <div
          className={`mx-auto flex items-center gap-3 px-4 py-4 ${employee ? "max-w-7xl" : "max-w-lg"}`}
        >
          <span className="text-lg font-bold">Banka</span>
          <span className="text-sm text-slate-500">
            {employee
              ? "Portal zaposlenih"
              : customer
                ? "Portal klijenata"
                : "Plaćanje karticom"}
          </span>
        </div>
      </header>
      <main
        className={`mx-auto px-4 py-8 ${portal ? "max-w-7xl" : "max-w-lg"}`}
      >
        {children}
      </main>
    </div>
  );
}
