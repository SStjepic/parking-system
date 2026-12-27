import { useState } from "react";
import { Link, NavLink, Outlet } from "react-router";
import { useAuth } from "../auth/AuthContext.js";

export function Layout() {
  const { user, logout } = useAuth();
  const [error, setError] = useState(null);

  async function handleLogout() {
    setError(null);
    try {
      await logout();
    } catch (e) {
      setError(e.message);
    }
  }

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900">
      <header className="border-b border-slate-200 bg-white">
        <nav className="mx-auto flex max-w-4xl items-center gap-4 px-4 py-3">
          <Link to="/" className="font-semibold">
            Parking sistem
          </Link>
          <NavLink to="/checkout" className="text-sm text-slate-700 hover:underline aria-[current=page]:font-semibold">
            Parkiranje
          </NavLink>
          <NavLink to="/zones" className="text-sm text-slate-700 hover:underline aria-[current=page]:font-semibold">
            Zone
          </NavLink>
          <NavLink to="/vehicles" className="text-sm text-slate-700 hover:underline aria-[current=page]:font-semibold">
            Vozila
          </NavLink>
          <NavLink to="/history" className="text-sm text-slate-700 hover:underline aria-[current=page]:font-semibold">
            Istorija
          </NavLink>
          <span className="ml-auto text-sm text-slate-600">{user.email}</span>
          <button
            type="button"
            onClick={handleLogout}
            className="rounded border border-slate-300 px-3 py-1 text-sm hover:bg-slate-100"
          >
            Odjavi se
          </button>
        </nav>
        {error && <p className="mx-auto max-w-4xl px-4 pb-2 text-sm text-red-600">{error}</p>}
      </header>
      <main className="mx-auto max-w-4xl px-4 py-6">
        <Outlet />
      </main>
    </div>
  );
}
