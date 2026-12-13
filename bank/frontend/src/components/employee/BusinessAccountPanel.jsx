import { useState } from "react";
import { openBusinessAccount } from "../../api/employeeApi.js";
import {
  DataValue,
  ErrorMessage,
  Modal,
  PageHeading,
  PrimaryButton,
  TextField,
} from "./EmployeeUi.jsx";

const EMPTY_BUSINESS = { businessName: "", taxId: "", email: "" };

export default function BusinessAccountPanel({ token }) {
  const [business, setBusiness] = useState(EMPTY_BUSINESS);
  const [opened, setOpened] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  function updateField(event) {
    const { name, value } = event.target;
    setBusiness((current) => ({ ...current, [name]: value }));
  }

  async function submit(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    setOpened(null);
    try {
      setOpened(await openBusinessAccount(token, business));
      setBusiness(EMPTY_BUSINESS);
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div>
      <PageHeading title="Registracija poslovnog klijenta" />
      <div className="space-y-5">
        {opened ? (
          <Modal
            title="Poslovni račun je otvoren"
            onClose={() => setOpened(null)}
          >
            <dl className="grid gap-4 sm:grid-cols-2">
              <DataValue label="Naziv" value={opened.customer.businessName} />
              <DataValue label="PIB" value={opened.customer.taxId} />
              <DataValue label="Email" value={opened.customer.email} />
              <DataValue
                label="Broj računa"
                value={opened.account.accountNumber}
              />
              <DataValue
                label="Početno stanje"
                value={`${opened.account.balance} ${opened.account.currency}`}
              />
            </dl>
          </Modal>
        ) : null}
        <form
          className="space-y-4 rounded-xl border border-slate-200 bg-white p-4"
          onSubmit={submit}
        >
          <TextField
            label="Naziv pravnog lica"
            name="businessName"
            maxLength={255}
            required
            value={business.businessName}
            onChange={updateField}
          />
          <TextField
            label="PIB"
            name="taxId"
            maxLength={11}
            required
            value={business.taxId}
            onChange={updateField}
            hint="Unesi PIB Srbije."
          />
          <TextField
            label="Kontakt email"
            name="email"
            type="email"
            maxLength={254}
            required
            value={business.email}
            onChange={updateField}
          />
          <ErrorMessage error={error} />
          <PrimaryButton type="submit" disabled={busy}>
            {busy ? "Registracija…" : "Registruj poslovni račun"}
          </PrimaryButton>
        </form>
      </div>
    </div>
  );
}
