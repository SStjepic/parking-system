export function Layout({
  email,
  role,
  onLogout,
  error,
  navigation,
  activeNavigation,
  onNavigationChange,
  children,
}) {
  return (
    <div className="min-h-screen bg-slate-50 text-slate-900">
      <header className="border-b border-slate-200 bg-white">
        <nav className="mx-auto flex max-w-7xl items-center gap-4 px-5 py-4 sm:px-8">
          <div className="flex min-w-0 items-center gap-3">
            <span className="flex size-10 shrink-0 items-center justify-center rounded-xl bg-indigo-600 text-sm font-bold tracking-wide text-white shadow-sm shadow-indigo-200">
              PSP
            </span>
            <div className="min-w-0">
              <p className="truncate text-sm font-semibold tracking-tight">Payment Service Provider</p>
              <p className="text-xs text-slate-500">Merchant operations</p>
            </div>
          </div>
          <div className="ml-auto flex items-center gap-3">
            <div className="hidden text-right sm:block">
              <p className="max-w-56 truncate text-sm font-medium">{email}</p>
              <p className="text-xs text-slate-500">
                {role === "SUPER_ADMIN" ? "Super admin" : "Merchant"}
              </p>
            </div>
            <button
              type="button"
              onClick={onLogout}
              className="rounded-lg border border-slate-300 bg-white px-3.5 py-2 text-sm font-medium text-slate-700 transition hover:border-slate-400 hover:bg-slate-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600"
            >
              Log out
            </button>
          </div>
        </nav>
        {navigation?.length > 0 && (
          <div className="border-t border-slate-100">
            <nav aria-label="Merchant navigation" className="mx-auto flex max-w-7xl gap-1 overflow-x-auto px-5 sm:px-8">
              {navigation.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  aria-current={activeNavigation === item.id ? "page" : undefined}
                  onClick={() => onNavigationChange(item.id)}
                  className={`shrink-0 border-b-2 px-4 py-3 text-sm font-medium transition focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-indigo-600 ${
                    activeNavigation === item.id
                      ? "border-indigo-600 text-indigo-700"
                      : "border-transparent text-slate-600 hover:border-slate-300 hover:text-slate-900"
                  }`}
                >
                  {item.label}
                </button>
              ))}
            </nav>
          </div>
        )}
        {error && (
          <p role="alert" className="mx-auto max-w-7xl px-5 pb-3 text-sm text-red-700 sm:px-8">
            {error}
          </p>
        )}
      </header>
      <main className="mx-auto max-w-7xl px-5 py-8 sm:px-8 sm:py-10">{children}</main>
    </div>
  );
}
