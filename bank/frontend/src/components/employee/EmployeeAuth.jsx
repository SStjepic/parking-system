import { useEffect, useState } from "react";
import QRCode from "qrcode";
import {
  changeEmployeePassword,
  confirmEmployeeMfa,
  fetchEmployeeProfile,
  loginEmployee,
  setupEmployeeMfa,
  verifyEmployeeMfa,
} from "../../api/employeeApi.js";
import {
  ErrorMessage,
  InfoMessage,
  PageHeading,
  PrimaryButton,
  SecondaryButton,
  TextField,
} from "./EmployeeUi.jsx";

function AuthCard({ children }) {
  return (
    <section className="mx-auto max-w-xl rounded-2xl border border-slate-200 bg-white p-5 shadow-sm sm:p-8">
      {children}
    </section>
  );
}

export default function EmployeeAuth({ onAuthenticated }) {
  const [credentials, setCredentials] = useState(null);
  const [setupData, setSetupData] = useState(null);
  const [qrDataUrl, setQrDataUrl] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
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
          });
        }
      });
    return () => {
      active = false;
    };
  }, [setupData]);

  async function acceptToken(nextCredentials) {
    setCredentials(nextCredentials);
    setSetupData(null);
    setQrDataUrl("");
    setCode("");
    if (nextCredentials.phase !== "FULL") {
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const profile = await fetchEmployeeProfile(nextCredentials.token);
      onAuthenticated({ token: nextCredentials.token, profile });
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
    }
  }

  async function submit(event, action) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await action();
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
      setCode("");
    }
  }

  async function handleLogin(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const nextCredentials = await loginEmployee(email, password);
      setPassword("");
      await acceptToken(nextCredentials);
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
      setPassword("");
    }
  }

  async function handlePasswordChange(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const nextCredentials = await changeEmployeePassword(
        credentials.token,
        currentPassword,
        newPassword,
      );
      setCurrentPassword("");
      setNewPassword("");
      await acceptToken(nextCredentials);
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
      setCurrentPassword("");
      setNewPassword("");
    }
  }

  async function beginMfaSetup() {
    setBusy(true);
    setError(null);
    setSetupData(null);
    setQrDataUrl("");
    try {
      setSetupData(await setupEmployeeMfa(credentials.token));
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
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
    setCode("");
    setError(null);
  }

  if (!credentials) {
    return (
      <AuthCard>
        <PageHeading title="Prijava zaposlenih" />
        <form className="space-y-4" onSubmit={handleLogin}>
          <TextField
            label="Poslovni email"
            type="email"
            autoComplete="username"
            maxLength={254}
            required
            value={email}
            onChange={(event) => setEmail(event.target.value)}
          />
          <TextField
            label="Lozinka"
            type="password"
            autoComplete="current-password"
            maxLength={200}
            required
            value={password}
            onChange={(event) => setPassword(event.target.value)}
          />
          <ErrorMessage error={error} />
          <PrimaryButton type="submit" disabled={busy} className="w-full">
            {busy ? "Provera…" : "Prijavi se"}
          </PrimaryButton>
        </form>
      </AuthCard>
    );
  }

  if (credentials.phase === "PASSWORD_CHANGE") {
    return (
      <AuthCard>
        <PageHeading
          title="Promena privremene lozinke"
          description="Postavi novu lozinku pre nastavka prijave."
        />
        <form className="space-y-4" onSubmit={handlePasswordChange}>
          <TextField
            label="Privremena lozinka"
            type="password"
            autoComplete="current-password"
            maxLength={200}
            required
            value={currentPassword}
            onChange={(event) => setCurrentPassword(event.target.value)}
          />
          <TextField
            label="Nova lozinka"
            type="password"
            autoComplete="new-password"
            maxLength={200}
            required
            value={newPassword}
            onChange={(event) => setNewPassword(event.target.value)}
            hint="12+ karaktera, slova i brojevi"
          />
          <ErrorMessage error={error} />
          <PrimaryButton type="submit" disabled={busy} className="w-full">
            {busy ? "Čuvanje…" : "Promeni lozinku"}
          </PrimaryButton>
          <SecondaryButton
            type="button"
            disabled={busy}
            onClick={returnToLogin}
            className="w-full"
          >
            Odjavi se
          </SecondaryButton>
        </form>
      </AuthCard>
    );
  }

  if (credentials.phase === "MFA_SETUP") {
    return (
      <AuthCard>
        <PageHeading
          title="Podesi autentikator"
          description="Skeniraj QR kod, pa unesi prvi kod."
        />
        <div className="space-y-4">
          {!setupData ? (
            <PrimaryButton
              type="button"
              onClick={beginMfaSetup}
              disabled={busy}
            >
              {busy ? "Priprema…" : "Prikaži QR kod"}
            </PrimaryButton>
          ) : (
            <>
              {qrDataUrl ? (
                <div className="flex justify-center rounded-xl bg-white p-3">
                  <img
                    className="h-60 w-60"
                    src={qrDataUrl}
                    alt="QR kod za podešavanje MFA"
                  />
                </div>
              ) : (
                <InfoMessage>
                  Pravim QR kod lokalno na ovom uređaju…
                </InfoMessage>
              )}
              <p className="text-sm text-slate-600">
                Ne možeš da skeniraš? Unesi tajnu ručno:
              </p>
              <p
                className="break-all rounded-lg bg-slate-100 p-3 font-mono text-sm"
                aria-label="TOTP tajna"
              >
                {setupData.secret}
              </p>
              <InfoMessage>
                Tajna se ne čuva u pregledaču. Završi podešavanje sada.
              </InfoMessage>
              <ErrorMessage error={error} />
              <form
                className="space-y-4"
                onSubmit={(event) =>
                  submit(event, async () => {
                    await acceptToken(
                      await confirmEmployeeMfa(credentials.token, code),
                    );
                  })
                }
              >
                <TextField
                  label="MFA kod (6 cifara)"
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
                <PrimaryButton
                  type="submit"
                  disabled={busy || code.length !== 6}
                  className="w-full"
                >
                  {busy ? "Provera…" : "Potvrdi MFA"}
                </PrimaryButton>
              </form>
            </>
          )}
          {!setupData ? <ErrorMessage error={error} /> : null}
          <SecondaryButton
            type="button"
            disabled={busy}
            onClick={returnToLogin}
            className="w-full"
          >
            Odjavi se
          </SecondaryButton>
        </div>
      </AuthCard>
    );
  }

  if (credentials.phase === "MFA_PENDING") {
    return (
      <AuthCard>
        <PageHeading
          title="Potvrdi prijavu"
          description="Unesi aktuelni kod iz autentikatora."
        />
        <form
          className="space-y-4"
          onSubmit={(event) =>
            submit(event, async () => {
              await acceptToken(
                await verifyEmployeeMfa(credentials.token, code),
              );
            })
          }
        >
          <TextField
            label="MFA kod (6 cifara)"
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
          <PrimaryButton
            type="submit"
            disabled={busy || code.length !== 6}
            className="w-full"
          >
            {busy ? "Provera…" : "Potvrdi i nastavi"}
          </PrimaryButton>
          <SecondaryButton
            type="button"
            disabled={busy}
            onClick={returnToLogin}
            className="w-full"
          >
            Odjavi se
          </SecondaryButton>
        </form>
      </AuthCard>
    );
  }

  return (
    <AuthCard>
      <PageHeading
        title="Provera sesije"
        description="Učitavam profil zaposlenog."
      />
      <ErrorMessage error={error} />
      {error ? (
        <div className="mt-4 flex flex-wrap gap-3">
          <PrimaryButton
            type="button"
            disabled={busy}
            onClick={() => acceptToken(credentials)}
          >
            Pokušaj ponovo
          </PrimaryButton>
          <SecondaryButton type="button" onClick={returnToLogin}>
            Odjavi se
          </SecondaryButton>
        </div>
      ) : null}
    </AuthCard>
  );
}
