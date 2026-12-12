export function Layout({ email, onLogout, error, children }) {
  return (
    <div className="min-h-screen bg-slate-50 text-slate-900">
      <header className="border-b border-slate-200 bg-white">
        <nav className="mx-auto flex max-w-4xl items-center gap-4 px-4 py-3">
          <span className="font-semibold">Payment Service Provider</span>
          <span className="ml-auto text-sm text-slate-600">{email}</span>
          <button
            type="button"
            onClick={onLogout}
            className="rounded border border-slate-300 px-3 py-1 text-sm hover:bg-slate-100"
          >
            Log out
          </button>
        </nav>
        {error && <p className="mx-auto max-w-4xl px-4 pb-2 text-sm text-red-600">{error}</p>}
      </header>
      <main className="mx-auto max-w-4xl px-4 py-6">{children}</main>
    </div>
  );
}
