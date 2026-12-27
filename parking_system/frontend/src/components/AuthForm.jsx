import { useState } from "react";
import { FormField } from "./FormField.jsx";

export function AuthForm({ title, submitLabel, onSubmit, footer, passwordHint }) {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event) {
    event.preventDefault();
    setSubmitting(true);
    setErrors({});
    setMessage(null);
    try {
      await onSubmit(email, password);
    } catch (error) {
      setErrors(error.errors ?? {});
      if (!error.errors || Object.keys(error.errors).length === 0) setMessage(error.message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-50 px-4 text-slate-900">
      <form onSubmit={handleSubmit} noValidate className="w-full max-w-sm space-y-4 rounded bg-white p-6 shadow">
        <h1 className="text-xl font-semibold">{title}</h1>
        {message && <p className="text-sm text-red-600">{message}</p>}
        <FormField
          label="E-pošta"
          type="email"
          autoComplete="email"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          error={errors.email}
          required
        />
        <FormField
          label="Lozinka"
          type="password"
          autoComplete={passwordHint ? "new-password" : "current-password"}
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          error={errors.password}
          required
        />
        {passwordHint && <p className="text-xs text-slate-600">{passwordHint}</p>}
        <button
          type="submit"
          disabled={submitting}
          className="w-full rounded bg-slate-900 px-3 py-2 text-white disabled:opacity-50"
        >
          {submitLabel}
        </button>
        <p className="text-sm text-slate-600">{footer}</p>
      </form>
    </div>
  );
}
