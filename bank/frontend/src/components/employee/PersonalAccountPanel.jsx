import { useState } from "react";
import { openPersonalAccount } from "../../api/employeeApi.js";
import {
  DataValue,
  ErrorMessage,
  Modal,
  PageHeading,
  PrimaryButton,
  TextField,
} from "./EmployeeUi.jsx";

const EMPTY_CUSTOMER = {
  firstName: "",
  lastName: "",
  jmbg: "",
  dateOfBirth: "",
  nationality: "",
  country: "",
  city: "",
  street: "",
  streetNumber: "",
  postalCode: "",
  email: "",
  phoneNumber: "",
  identificationDocumentType: "IDENTITY_CARD",
  identificationDocumentNumber: "",
  identificationDocumentExpiryDate: "",
};

const SECTIONS = [
  {
    title: "Lični podaci",
    fields: [
      {
        name: "firstName",
        label: "Ime",
        maxLength: 100,
        autoComplete: "given-name",
      },
      {
        name: "lastName",
        label: "Prezime",
        maxLength: 100,
        autoComplete: "family-name",
      },
      {
        name: "jmbg",
        label: "JMBG",
        maxLength: 13,
        pattern: "[0-9]{13}",
        inputMode: "numeric",
        autoComplete: "off",
      },
      { name: "dateOfBirth", label: "Datum rođenja", type: "date" },
      { name: "nationality", label: "Državljanstvo", maxLength: 100 },
    ],
  },
  {
    title: "Adresa",
    fields: [
      {
        name: "country",
        label: "Država",
        maxLength: 100,
        autoComplete: "country-name",
      },
      {
        name: "city",
        label: "Grad",
        maxLength: 100,
        autoComplete: "address-level2",
      },
      {
        name: "street",
        label: "Ulica",
        maxLength: 150,
        autoComplete: "street-address",
      },
      { name: "streetNumber", label: "Broj", maxLength: 32 },
      {
        name: "postalCode",
        label: "Poštanski broj",
        maxLength: 20,
        autoComplete: "postal-code",
      },
    ],
  },
  {
    title: "Kontakt i identifikacioni dokument",
    fields: [
      {
        name: "email",
        label: "Email adresa",
        type: "email",
        maxLength: 255,
        autoComplete: "email",
      },
      {
        name: "phoneNumber",
        label: "Broj telefona",
        type: "tel",
        maxLength: 30,
        pattern: "\\+?[0-9][0-9 ()-]{6,28}",
        autoComplete: "tel",
      },
      {
        name: "identificationDocumentNumber",
        label: "Broj dokumenta",
        maxLength: 32,
        autoComplete: "off",
      },
      {
        name: "identificationDocumentExpiryDate",
        label: "Datum isteka dokumenta",
        type: "date",
      },
    ],
  },
];

export default function PersonalAccountPanel({ token, onAccountOpened }) {
  const [customer, setCustomer] = useState(EMPTY_CUSTOMER);
  const [documentType, setDocumentType] = useState("IDENTITY_CARD");
  const [opened, setOpened] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  function updateField(event) {
    const { name, value } = event.target;
    setCustomer((current) => ({ ...current, [name]: value }));
  }

  async function submit(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    setOpened(null);
    try {
      const response = await openPersonalAccount(token, {
        ...customer,
        identificationDocumentType: documentType,
      });
      setOpened(response);
      setCustomer(EMPTY_CUSTOMER);
      setDocumentType("IDENTITY_CARD");
      onAccountOpened(response.account.id);
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div>
      <PageHeading title="Otvaranje računa fizičkom licu" />
      <div className="space-y-5">
        {opened ? (
          <Modal title="Račun je otvoren" onClose={() => setOpened(null)}>
            <p className="mb-4 text-sm text-slate-600">
              Privremena lozinka je dostupna samo sada.
            </p>
            <dl className="grid gap-4 sm:grid-cols-2">
              <DataValue label="Klijent" value={opened.customer.fullName} />
              <DataValue label="Email" value={opened.customer.email} />
              <DataValue
                label="Broj računa"
                value={opened.account.accountNumber}
              />
              <DataValue
                label="Stanje"
                value={`${opened.account.balance} ${opened.account.currency}`}
              />
              <DataValue
                label="ID računa za izdavanje kartice"
                value={opened.account.id}
                compact
              />
              <DataValue
                label="Privremena lozinka"
                value={opened.temporaryPassword}
                sensitive
              />
            </dl>
          </Modal>
        ) : null}

        <form className="space-y-6" onSubmit={submit}>
          {SECTIONS.map((section) => (
            <fieldset
              key={section.title}
              className="rounded-xl border border-slate-200 bg-white p-4"
            >
              <legend className="px-2 text-sm font-semibold text-slate-800">
                {section.title}
              </legend>
              <div className="grid gap-4 sm:grid-cols-2">
                {section.fields.map((field) => (
                  <TextField
                    key={field.name}
                    {...field}
                    required
                    value={customer[field.name]}
                    onChange={updateField}
                  />
                ))}
                {section.title === "Kontakt i identifikacioni dokument" ? (
                  <label className="block text-sm font-medium text-slate-700">
                    Tip dokumenta
                    <select
                      className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm outline-none focus:border-blue-600 focus:ring-2 focus:ring-blue-100"
                      required
                      value={documentType}
                      onChange={(event) => setDocumentType(event.target.value)}
                    >
                      <option value="IDENTITY_CARD">Lična karta</option>
                      <option value="PASSPORT">Pasoš</option>
                    </select>
                  </label>
                ) : null}
              </div>
            </fieldset>
          ))}
          <ErrorMessage error={error} />
          <PrimaryButton type="submit" disabled={busy}>
            {busy ? "Otvaranje računa…" : "Otvori lični račun"}
          </PrimaryButton>
        </form>
      </div>
    </div>
  );
}
