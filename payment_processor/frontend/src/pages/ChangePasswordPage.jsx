import { useState } from "react";
import { FormField } from "../components/FormField.jsx";
import { Layout } from "../components/Layout.jsx";

export function ChangePasswordPage({ email, onLogout, onSubmit }) {
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const [logoutError, setLogoutError] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event) {
    event.preventDefault();
    const validationErrors = {};
    const newPasswordBytes = new TextEncoder().encode(newPassword).length;

    if (!currentPassword) validationErrors.currentPassword = "Enter your current password.";
    if (newPasswordBytes < 12 || newPasswordBytes > 72) {
      validationErrors.newPassword = "Use a password between 12 and 72 UTF-8 bytes.";
    } else if (!/[A-Za-z]/.test(newPassword) || !/\d/.test(newPassword)) {
      validationErrors.newPassword = "Include at least one letter and one number.";
    } else if (newPassword === currentPassword) {
      validationErrors.newPassword = "Choose a password different from your current password.";
    }
    if (confirmPassword !== newPassword) {
      validationErrors.confirmPassword = "The passwords do not match.";
    }

    setErrors(validationErrors);
    setMessage(null);
    if (Object.keys(validationErrors).length > 0) return;

    setSubmitting(true);
    try {
      await onSubmit(currentPassword, newPassword);
    } catch (error) {
      setErrors(error.errors ?? {});
      if (!error.errors || Object.keys(error.errors).length === 0) setMessage(error.message);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleLogout() {
    setLogoutError(null);
    try {
      await onLogout();
    } catch (error) {
      setLogoutError(error.message);
    }
  }

  return (
    <Layout email={email} role="MERCHANT" onLogout={handleLogout} error={logoutError}>
      <div className="mx-auto grid max-w-5xl gap-8 lg:grid-cols-[minmax(0,1fr)_minmax(280px,0.8fr)] lg:items-center">
        <section>
          <p className="text-sm font-semibold text-indigo-700">Secure your merchant account</p>
          <h1 className="mt-3 text-3xl font-semibold tracking-tight text-slate-950">Set a new password</h1>
          <p className="mt-3 max-w-xl text-sm leading-6 text-slate-600">
            Before opening your merchant workspace, replace the temporary password from your invitation with a password only you know.
          </p>
          <div className="mt-6 flex items-start gap-3 rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm leading-6 text-amber-950">
            <span className="font-semibold" aria-hidden="true">!</span>
            <p>Your temporary password expires 72 hours after it was issued. If it has expired, contact your PSP administrator for a new invitation.</p>
          </div>
        </section>

        <form onSubmit={handleSubmit} noValidate className="space-y-5 rounded-2xl border border-slate-200 bg-white p-6 shadow-sm sm:p-8">
          <div>
            <h2 className="text-lg font-semibold tracking-tight">Change password</h2>
            <p className="mt-1 text-sm text-slate-600">Your password is sent only to the PSP over this protected session.</p>
          </div>
          {message && <p role="alert" className="rounded-lg bg-rose-50 p-3 text-sm text-rose-800">{message}</p>}
          <FormField
            label="Current temporary password"
            type="password"
            autoComplete="current-password"
            value={currentPassword}
            onChange={(event) => setCurrentPassword(event.target.value)}
            error={errors.currentPassword}
            required
          />
          <FormField
            label="New password"
            type="password"
            autoComplete="new-password"
            value={newPassword}
            onChange={(event) => setNewPassword(event.target.value)}
            error={errors.newPassword}
            required
          />
          <FormField
            label="Confirm new password"
            type="password"
            autoComplete="new-password"
            value={confirmPassword}
            onChange={(event) => setConfirmPassword(event.target.value)}
            error={errors.confirmPassword}
            required
          />
          <p className="text-xs leading-5 text-slate-500">Use 12–72 UTF-8 bytes, including at least one letter and one number.</p>
          <button
            type="submit"
            disabled={submitting}
            className="w-full rounded-lg bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600 disabled:cursor-not-allowed disabled:opacity-60"
          >
            {submitting ? "Updating password…" : "Set new password"}
          </button>
        </form>
      </div>
    </Layout>
  );
}