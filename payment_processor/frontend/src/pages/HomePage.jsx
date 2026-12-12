import { useState } from "react";
import { Layout } from "../components/Layout.jsx";

export function HomePage({ email, onLogout }) {
  const [error, setError] = useState(null);

  async function handleLogout() {
    setError(null);
    try {
      await onLogout();
    } catch (logoutError) {
      setError(logoutError.message);
    }
  }

  return (
    <Layout email={email} onLogout={handleLogout} error={error}>
      <section>
        <h1 className="text-2xl font-semibold">Welcome</h1>
        <p className="mt-2 text-slate-600">Logged in as {email}.</p>
      </section>
    </Layout>
  );
}
