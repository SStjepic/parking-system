import { useState } from "react";
import { issueCard } from "../../api/employeeApi.js";
import {
  DataValue,
  ErrorMessage,
  Modal,
  PageHeading,
  PrimaryButton,
  SelectField,
  TextField,
} from "./EmployeeUi.jsx";

export default function CardIssuancePanel({ token, initialAccountId = "" }) {
  const [accountId, setAccountId] = useState(initialAccountId);
  const [brand, setBrand] = useState("VISA");
  const [issuedCard, setIssuedCard] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  async function submit(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    setIssuedCard(null);
    try {
      const randomUUID = globalThis.crypto?.randomUUID;
      if (typeof randomUUID !== "function") {
        throw new Error(
          "Ovaj browser ne podržava bezbedno generisanje idempotency ključa.",
        );
      }
      const result = await issueCard(
        token,
        accountId.trim(),
        brand,
        randomUUID.call(globalThis.crypto),
      );
      setIssuedCard(result);
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div>
      <PageHeading title="Izdavanje kartice" />
      <div className="space-y-5">
        {issuedCard ? (
          <Modal title="Kartica je izdata" onClose={() => setIssuedCard(null)}>
            <p className="mb-4 text-sm text-amber-800">
              PAN i CVV se prikazuju samo dok je ovaj prozor otvoren.
            </p>
            <dl className="grid gap-4 sm:grid-cols-2">
              <DataValue label="PAN" value={issuedCard.pan} sensitive />
              <DataValue label="CVV" value={issuedCard.cvv} sensitive />
              <DataValue label="Važi do" value={issuedCard.expiry} />
              <DataValue
                label="Vlasnik kartice"
                value={issuedCard.cardHolderName}
              />
              <DataValue label="Brend" value={issuedCard.brand} />
              <DataValue label="ID kartice" value={issuedCard.cardId} compact />
            </dl>
          </Modal>
        ) : null}
        <form
          className="space-y-4 rounded-xl border border-slate-200 bg-white p-4"
          onSubmit={submit}
        >
          <TextField
            label="ID računa"
            required
            value={accountId}
            onChange={(event) => setAccountId(event.target.value)}
            autoComplete="off"
          />
          <SelectField
            label="Brend kartice"
            value={brand}
            onChange={(event) => setBrand(event.target.value)}
          >
            <option value="VISA">Visa</option>
            <option value="MASTERCARD">Mastercard</option>
            <option value="DINACARD">DinaCard</option>
          </SelectField>
          <ErrorMessage error={error} />
          <PrimaryButton type="submit" disabled={busy || !accountId.trim()}>
            {busy ? "Izdavanje…" : "Izdaj karticu"}
          </PrimaryButton>
        </form>
      </div>
    </div>
  );
}
