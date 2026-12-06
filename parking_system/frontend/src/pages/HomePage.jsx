import { Link } from "react-router";
import { useAuth } from "../auth/AuthContext.js";

export function HomePage() {
  const { user } = useAuth();
  return (
    <section>
      <h1 className="text-2xl font-semibold">Welcome</h1>
      <p className="mt-2 text-slate-600">Logged in as {user.email}.</p>
      <Link to="/checkout" className="mt-4 inline-block rounded bg-slate-900 px-3 py-2 text-white">
        Start parking
      </Link>
    </section>
  );
}
