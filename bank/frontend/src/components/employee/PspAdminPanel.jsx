import { useState } from "react";
import { registerMerchant, rotateMerchantKey } from "../../api/employeeApi.js";
import {
  DataValue,
  ErrorMessage,
  Modal,
  PageHeading,
  PrimaryButton,
  TextField,
} from "./EmployeeUi.jsx";

const EMPTY_REGISTRATION = { pspTaxId: "", callbackUrl: "" };

function codeInput(event) {
  return event.target.value.replace(/\D/g, "").slice(0, 6);
}

export default function PspAdminPanel({ token }) {
  const [registration, setRegistration] = useState(EMPTY_REGISTRATION);
  const [registrationCode, setRegistrationCode] = useState("");
  const [registrationResult, setRegistrationResult] = useState(null);
  const [merchantId, setMerchantId] = useState("");
  const [rotationCode, setRotationCode] = useState("");
  const [rotatedKey, setRotatedKey] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  async function submitRegistration(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    setRegistrationResult(null);
    setRotatedKey(null);
    const code = registrationCode;
    setRegistrationCode("");
    try {
      const result = await registerMerchant(token, code, registration);
      setRegistrationResult(result);
      setMerchantId(result.merchantId);
      setRegistration(EMPTY_REGISTRATION);
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
    }
  }

  async function submitRotation(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    setRegistrationResult(null);
    setRotatedKey(null);
    const code = rotationCode;
    setRotationCode("");
    try {
      setRotatedKey(await rotateMerchantKey(token, code, merchantId.trim()));
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div>
      <PageHeading title="PSP integracija" />
      <div className="space-y-5">
        {registrationResult ? (
          <Modal
            title="PSP kredencijali - prikazuju se jednom"
            onClose={() => setRegistrationResult(null)}
          >
            <p className="mb-4 text-sm text-amber-800">
              Sačuvaj HMAC ključ bezbedno. Nakon zatvaranja ne može ponovo da se
              preuzme.
            </p>
            <dl className="grid gap-3 sm:grid-cols-2">
              <DataValue
                label="Merchant ID"
                value={registrationResult.merchantId}
              />
              <DataValue label="PSP naziv" value={registrationResult.name} />
              <DataValue
                label="Callback URL"
                value={registrationResult.callbackUrl}
              />
              <DataValue
                label="HMAC ključ"
                value={registrationResult.hmacKey}
                sensitive
              />
            </dl>
          </Modal>
        ) : null}
        {rotatedKey ? (
          <Modal
            title="Novi ključ — stari više ne važi"
            onClose={() => setRotatedKey(null)}
          >
            <p className="mb-4 text-sm text-amber-800">
              Sačuvaj HMAC ključ bezbedno. Nakon zatvaranja ne može ponovo da se
              preuzme.
            </p>
            <dl className="grid gap-3 sm:grid-cols-2">
              <DataValue label="Merchant ID" value={rotatedKey.merchantId} />
              <DataValue
                label="Novi HMAC ključ"
                value={rotatedKey.hmacKey}
                sensitive
              />
            </dl>
          </Modal>
        ) : null}
        <ErrorMessage error={error} />

        <form
          className="space-y-4 rounded-xl border border-slate-200 bg-white p-4"
          onSubmit={submitRegistration}
        >
          <h3 className="font-semibold text-slate-900">
            Kreiraj PSP integraciju
          </h3>
          <TextField
            label="PIB PSP-a"
            maxLength={11}
            required
            value={registration.pspTaxId}
            onChange={(event) =>
              setRegistration((current) => ({
                ...current,
                pspTaxId: event.target.value,
              }))
            }
          />
          <TextField
            label="Callback URL (Banka → PSP)"
            type="url"
            maxLength={512}
            required
            value={registration.callbackUrl}
            onChange={(event) =>
              setRegistration((current) => ({
                ...current,
                callbackUrl: event.target.value,
              }))
            }
            hint="Serverski Banka → PSP endpoint. U produkciji koristi HTTPS."
          />
          <TextField
            label="MFA kod administratora (6 cifara)"
            inputMode="numeric"
            autoComplete="one-time-code"
            pattern="[0-9]{6}"
            maxLength={6}
            required
            value={registrationCode}
            onChange={(event) => setRegistrationCode(codeInput(event))}
          />
          <PrimaryButton
            type="submit"
            disabled={busy || registrationCode.length !== 6}
          >
            {busy ? "Registracija…" : "Registruj PSP"}
          </PrimaryButton>
        </form>

        <form
          className="space-y-4 rounded-xl border border-slate-200 bg-white p-4"
          onSubmit={submitRotation}
        >
          <h3 className="font-semibold text-slate-900">
            Rotiraj PSP HMAC ključ
          </h3>
          <TextField
            label="Poznati merchant ID"
            required
            autoComplete="off"
            value={merchantId}
            onChange={(event) => setMerchantId(event.target.value)}
          />
          <TextField
            label="MFA kod administratora (6 cifara)"
            inputMode="numeric"
            autoComplete="one-time-code"
            pattern="[0-9]{6}"
            maxLength={6}
            required
            value={rotationCode}
            onChange={(event) => setRotationCode(codeInput(event))}
          />
          <PrimaryButton
            type="submit"
            disabled={busy || !merchantId.trim() || rotationCode.length !== 6}
          >
            {busy ? "Rotacija…" : "Rotiraj ključ"}
          </PrimaryButton>
        </form>
      </div>
    </div>
  );
}
