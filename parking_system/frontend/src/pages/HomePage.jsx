import { useAuth } from "../auth/AuthContext.js";

export function HomePage() {
  const { user } = useAuth();
  return (
    <section>
      <h1 className="text-2xl font-semibold">Welcome</h1>
      <p className="mt-2 text-slate-600">Logged in as {user.email}.</p>
    </section>
  );
}
