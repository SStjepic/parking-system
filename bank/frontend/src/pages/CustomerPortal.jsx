import { useEffect, useId, useState } from "react";
import QRCode from "qrcode";
import {
  changeCustomerPassword,
  confirmCustomerMfa,
  CustomerApiError,
  loginCustomer,
  setupCustomerMfa,
  verifyCustomerMfa,
} from "../api/customerApi.js";

function Field({ label, className = "", ...props }) {
  const id = useId();
  return (
    <label
      htmlFor={id}
      className={`block text-sm font-medium text-slate-700 ${className}`}
    >
      {label}
      <input
        id={id}
        className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 shadow-sm outline-none transition focus:border-blue-600 focus:ring-2 focus:ring-blue-100 disabled:bg-slate-100"
        {...props}
      />
    </label>
  );
}

function ActionButton({ children, className = "", ...props }) {
  return (
    <button
      className={`inline-flex min-h-10 items-center justify-center rounded-lg bg-blue-700 px-4 py-2 text-sm font-semibold text-white transition hover:bg-blue-800 focus:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-60 ${className}`}
      {...props}
    >
      {children}
    </button>
  );
}

function AuthPanel({ title, description, children }) {
  return (
    <section className="mx-auto max-w-xl rounded-2xl border border-slate-200 bg-white p-5 shadow-sm sm:p-8">
      <div className="mb-6">
        <h1 className="text-xl font-bold tracking-tight text-slate-900">
          {title}
        </h1>
        {description ? (
          <p className="mt-2 text-sm leading-6 text-slate-600">{description}</p>
        ) : null}
      </div>
      {children}
    </section>
  );
}

function ErrorMessage({ error }) {
  if (!error) {
    return null;
  }
  const fields = Object.entries(error.fieldErrors ?? {});
  return (
    <div
      role="alert"
      className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
    >
      <p>{error.message}</p>
      {fields.length > 0 ? (
        <ul className="mt-2 list-inside list-disc">
          {fields.map(([field, message]) => (
            <li key={field}>
              {field}: {message}
            </li>
          ))}
        </ul>
      ) : null}
    </div>
  );
}

function localError(message) {
  return new CustomerApiError(400, { message });
}

export default function CustomerPortal() {
  const [credentials, setCredentials] = useState(null);
  const [setupData, setSetupData] = useState(null);
  const [qrDataUrl, setQrDataUrl] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [code, setCode] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  useEffect(() => {
    let active = true;
    if (!setupData?.otpauthUri) {
      return () => {
        active = false;
      };
    }
    QRCode.toDataURL(setupData.otpauthUri, { width: 240, margin: 2 })
      .then((dataUrl) => {
        if (active) {
          setQrDataUrl(dataUrl);
        }
      })
      .catch(() => {
        if (active) {
          setError({
            message:
              "QR kod nije moguće napraviti. Pokreni MFA podešavanje ponovo.",
            fieldErrors: {},
          });
        }
      });
    return () => {
      active = false;
    };
  }, [setupData]);

  async function acceptCredentials(nextCredentials) {
    setCredentials(nextCredentials);
    setCode("");
    setSetupData(null);
    setQrDataUrl("");
    if (nextCredentials.phase === "MFA_SETUP") {
      try {
        setSetupData(await setupCustomerMfa(nextCredentials.token));
      } catch (requestError) {
        setError(requestError);
      }
    }
  }

  async function handleLogin(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const nextCredentials = await loginCustomer(email, password);
      setPassword("");
      await acceptCredentials(nextCredentials);
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
      setPassword("");
    }
  }

  async function handlePasswordChange(event) {
    event.preventDefault();
    if (newPassword !== confirmPassword) {
      setError(localError("Nova lozinka i potvrda se ne podudaraju."));
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const nextCredentials = await changeCustomerPassword(
        credentials.token,
        currentPassword,
        newPassword,
      );
      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
      await acceptCredentials(nextCredentials);
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
    }
  }

  async function retryMfaSetup() {
    setBusy(true);
    setError(null);
    try {
      setSetupData(await setupCustomerMfa(credentials.token));
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
    }
  }

  async function handleCode(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const nextCredentials =
        credentials.phase === "MFA_SETUP"
          ? await confirmCustomerMfa(credentials.token, code)
          : await verifyCustomerMfa(credentials.token, code);
      await acceptCredentials(nextCredentials);
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
      setCode("");
    }
  }

  function returnToLogin() {
    setCredentials(null);
    setSetupData(null);
    setQrDataUrl("");
    setEmail("");
    setPassword("");
    setCurrentPassword("");
    setNewPassword("");
    setConfirmPassword("");
    setCode("");
    setError(null);
  }

  if (!credentials) {
    return (
      <AuthPanel title="Prijava klijenta">
        <form className="space-y-4" onSubmit={handleLogin}>
          <Field
            label="Email adresa"
            type="email"
            autoComplete="username"
            maxLength={255}
            required
            value={email}
            onChange={(event) => setEmail(event.target.value)}
          />
          <Field
            label="Lozinka"
            type="password"
            autoComplete="current-password"
            maxLength={200}
            required
            value={password}
            onChange={(event) => setPassword(event.target.value)}
          />
          <ErrorMessage error={error} />
          <ActionButton type="submit" disabled={busy} className="w-full">
            {busy ? "Provera…" : "Prijavi se"}
          </ActionButton>
        </form>
      </AuthPanel>
    );
  }

  if (credentials.phase === "PASSWORD_CHANGE") {
    return (
      <AuthPanel
        title="Promena privremene lozinke"
        description="Postavi novu lozinku pre nastavka. Koristi najmanje 12 znakova, slova i cifre"
      >
        <form className="space-y-4" onSubmit={handlePasswordChange}>
          <Field
            label="Privremena lozinka"
            type="password"
            autoComplete="current-password"
            maxLength={200}
            required
            value={currentPassword}
            onChange={(event) => setCurrentPassword(event.target.value)}
          />
          <Field
            label="Nova lozinka"
            type="password"
            autoComplete="new-password"
            maxLength={200}
            required
            value={newPassword}
            onChange={(event) => setNewPassword(event.target.value)}
          />
          <Field
            label="Ponovi novu lozinku"
            type="password"
            autoComplete="new-password"
            maxLength={200}
            required
            value={confirmPassword}
            onChange={(event) => setConfirmPassword(event.target.value)}
          />
          <ErrorMessage error={error} />
          <ActionButton type="submit" disabled={busy} className="w-full">
            {busy ? "Čuvanje…" : "Promeni lozinku"}
          </ActionButton>
          <button
            type="button"
            className="w-full rounded-md px-2 py-2 text-sm font-medium text-slate-600 hover:bg-slate-50 focus:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2"
            onClick={returnToLogin}
          >
            Odustani i vrati se na prijavu
          </button>
        </form>
      </AuthPanel>
    );
  }

  if (credentials.phase === "MFA_SETUP") {
    return (
      <AuthPanel
        title="Podesi potvrdu u dva koraka"
        description="Skeniraj QR kod aplikacijom za autentifikaciju, a zatim unesi njen šestocifreni kod."
      >
        <div className="space-y-5">
          {setupData ? (
            <div className="grid gap-4 rounded-xl border border-slate-200 bg-slate-50 p-4 sm:grid-cols-[auto_1fr] sm:items-center">
              {qrDataUrl ? (
                <img
                  className="mx-auto h-60 w-60 rounded-lg bg-white p-2"
                  src={qrDataUrl}
                  alt="QR kod za podešavanje MFA"
                />
              ) : (
                <div
                  className="flex h-60 w-60 items-center justify-center rounded-lg bg-white text-sm text-slate-500"
                  role="status"
                >
                  Priprema QR koda…
                </div>
              )}
              <div className="min-w-0 space-y-2">
                <p className="text-sm font-medium text-slate-800">
                  Ako ne možeš da skeniraš QR kod, unesi ovaj ključ ručno:
                </p>
                <code className="block break-all rounded-lg border border-slate-200 bg-white p-3 text-sm text-slate-900">
                  {setupData.secret}
                </code>
                <p className="text-xs leading-5 text-slate-600">
                  Ključ je privatan. Nemoj ga deliti; biće uklonjen kada
                  napustiš ovaj korak.
                </p>
              </div>
            </div>
          ) : (
            <div className="space-y-3">
              <p className="text-sm text-slate-600">
                MFA podešavanje nije učitano. Pokušaj ponovo da dobiješ QR kod.
              </p>
              <ActionButton
                type="button"
                disabled={busy}
                onClick={retryMfaSetup}
              >
                {busy ? "Učitavanje…" : "Prikaži QR kod"}
              </ActionButton>
            </div>
          )}
          <form className="space-y-4" onSubmit={handleCode}>
            <Field
              label="Šestocifreni kod iz aplikacije"
              type="text"
              inputMode="numeric"
              autoComplete="one-time-code"
              pattern="[0-9]{6}"
              maxLength={6}
              required
              value={code}
              onChange={(event) =>
                setCode(event.target.value.replace(/\D/g, "").slice(0, 6))
              }
            />
            <ErrorMessage error={error} />
            <ActionButton
              type="submit"
              disabled={busy || !setupData || code.length !== 6}
              className="w-full"
            >
              {busy ? "Potvrda…" : "Potvrdi MFA"}
            </ActionButton>
          </form>
          <button
            type="button"
            className="w-full rounded-md px-2 py-2 text-sm font-medium text-slate-600 hover:bg-slate-50 focus:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2"
            onClick={returnToLogin}
          >
            Odjavi se
          </button>
        </div>
      </AuthPanel>
    );
  }

  if (credentials.phase === "MFA_PENDING") {
    return (
      <AuthPanel
        title="Potvrdi prijavu"
        description="Unesi aktuelni šestocifreni kod iz aplikacije za autentifikaciju."
      >
        <form className="space-y-4" onSubmit={handleCode}>
          <Field
            label="Šestocifreni kod"
            type="text"
            inputMode="numeric"
            autoComplete="one-time-code"
            pattern="[0-9]{6}"
            maxLength={6}
            required
            value={code}
            onChange={(event) =>
              setCode(event.target.value.replace(/\D/g, "").slice(0, 6))
            }
          />
          <ErrorMessage error={error} />
          <ActionButton
            type="submit"
            disabled={busy || code.length !== 6}
            className="w-full"
          >
            {busy ? "Provera…" : "Potvrdi prijavu"}
          </ActionButton>
          <button
            type="button"
            className="w-full rounded-md px-2 py-2 text-sm font-medium text-slate-600 hover:bg-slate-50 focus:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2"
            onClick={returnToLogin}
          >
            Odjavi se
          </button>
        </form>
      </AuthPanel>
    );
  }

  return (
    <AuthPanel
      title="Prijava je završena"
      description={`Uspešno si se prijavio kao ${email}.`}
    >
      <div className="space-y-4">
        <div
          className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900"
          role="status"
        >
          Uspešna aktivacija naloga
        </div>
        <ActionButton type="button" className="w-full" onClick={returnToLogin}>
          Odjavi se
        </ActionButton>
      </div>
    </AuthPanel>
  );
}
