import { useCallback, useEffect, useState } from "react";
import {
  createEmployee,
  listEmployees,
  resetEmployeeMfa,
  resetEmployeePassword,
  setEmployeeStatus,
} from "../../api/employeeApi.js";
import {
  DataValue,
  ErrorMessage,
  InfoMessage,
  Modal,
  PageHeading,
  PrimaryButton,
  SecondaryButton,
  SelectField,
  TextField,
} from "./EmployeeUi.jsx";

const EMPTY_EMPLOYEE = {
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

const EMPLOYEE_SECTIONS = [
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
      {
        name: "dateOfBirth",
        label: "Datum rođenja",
        type: "date",
        autoComplete: "bday",
      },
      { name: "nationality", label: "Državljanstvo", maxLength: 100 },
    ],
  },
  {
    title: "Adresa",
    fields: [
      { name: "country", label: "Država", maxLength: 100 },
      { name: "city", label: "Grad", maxLength: 100 },
      { name: "street", label: "Ulica", maxLength: 150 },
      { name: "streetNumber", label: "Broj", maxLength: 32 },
      { name: "postalCode", label: "Poštanski broj", maxLength: 20 },
    ],
  },
  {
    title: "Kontakt i dokument",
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
        pattern: "[A-Za-z0-9][A-Za-z0-9 /-]{0,31}",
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

function displayDate(value) {
  if (!value) {
    return "—";
  }
  return new Intl.DateTimeFormat("sr-RS", {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(new Date(value));
}

function getActionConfirmation(action) {
  if (action.kind === "status") {
    return action.active
      ? {
          title: "Aktivirati zaposlenog?",
          description: `Nalog zaposlenog ${action.employee.fullName} ponovo će omogućiti prijavu.`,
          confirmLabel: "Aktiviraj zaposlenog",
        }
      : {
          title: "Deaktivirati zaposlenog?",
          description: `${action.employee.fullName} neće moći da se prijavi dok administrator ponovo ne aktivira nalog.`,
          confirmLabel: "Deaktiviraj zaposlenog",
        };
  }
  if (action.kind === "password") {
    return {
      title: "Resetovati lozinku?",
      description: `Za zaposlenog ${action.employee.fullName} biće generisana nova privremena lozinka, a postojeće sesije će biti poništene. Lozinka će biti prikazana samo jednom.`,
      confirmLabel: "Resetuj lozinku",
    };
  }
  return {
    title: "Resetovati MFA?",
    description: `MFA podešavanje za zaposlenog ${action.employee.fullName} biće uklonjeno. Zaposleni će morati ponovo da podesi MFA pri sledećoj prijavi.`,
    confirmLabel: "Resetuj MFA",
  };
}

export default function EmployeeAdminPanel({ token }) {
  const [employees, setEmployees] = useState([]);
  const [loaded, setLoaded] = useState(false);
  const [loading, setLoading] = useState(true);
  const [employee, setEmployee] = useState(EMPTY_EMPLOYEE);
  const [createCode, setCreateCode] = useState("");
  const [created, setCreated] = useState(null);
  const [pendingAction, setPendingAction] = useState(null);
  const [actionCode, setActionCode] = useState("");
  const [actionMessage, setActionMessage] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const actionConfirmation = pendingAction
    ? getActionConfirmation(pendingAction)
    : null;

  function closeActionModal() {
    if (busy) {
      return;
    }
    setPendingAction(null);
    setActionCode("");
    setError(null);
  }

  const refreshEmployees = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setEmployees(await listEmployees(token));
      setLoaded(true);
    } catch (requestError) {
      setError(requestError);
    } finally {
      setLoading(false);
    }
  }, [token]);

  useEffect(() => {
    let active = true;
    listEmployees(token)
      .then((result) => {
        if (active) {
          setEmployees(result);
          setLoaded(true);
        }
      })
      .catch((requestError) => {
        if (active) {
          setError(requestError);
        }
      })
      .finally(() => {
        if (active) {
          setLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, [token]);

  async function submitCreate(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    setCreated(null);
    const code = createCode;
    setCreateCode("");
    try {
      const response = await createEmployee(token, code, employee);
      setCreated(response);
      setEmployee(EMPTY_EMPLOYEE);
      await refreshEmployees();
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
    }
  }

  async function submitAction(event) {
    event.preventDefault();
    if (!pendingAction) {
      return;
    }
    setBusy(true);
    setError(null);
    setCreated(null);
    const code = actionCode;
    const action = pendingAction;
    setActionCode("");
    try {
      if (action.kind === "status") {
        await setEmployeeStatus(token, action.employee.id, action.active, code);
        setActionMessage(
          action.active
            ? "Zaposleni je aktiviran."
            : "Zaposleni je deaktiviran.",
        );
      } else if (action.kind === "password") {
        const response = await resetEmployeePassword(
          token,
          action.employee.id,
          code,
        );
        setCreated({
          employee: action.employee,
          temporaryPassword: response.temporaryPassword,
        });
        setActionMessage(
          "Lozinka je resetovana. Postojeće sesije su poništene.",
        );
      } else {
        await resetEmployeeMfa(token, action.employee.id, code);
        setActionMessage(
          "MFA je resetovana. Zaposleni će je ponovo podesiti pri sledećoj prijavi.",
        );
      }
      setPendingAction(null);
      await refreshEmployees();
    } catch (requestError) {
      setError(requestError);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div>
      <PageHeading title="Administracija zaposlenih" />
      <div className="space-y-5">
        <InfoMessage>Privremena lozinka prikazuje se samo jednom.</InfoMessage>
        {created ? (
          <Modal
            title="Privremena lozinka — jednokratni prikaz"
            onClose={() => setCreated(null)}
          >
            <p className="mb-4 text-sm text-slate-600">
              Predaj lozinku zaposlenom bezbednim kanalom.
            </p>
            <dl className="grid gap-4 sm:grid-cols-2">
              <DataValue label="Zaposleni" value={created.employee.fullName} />
              <DataValue label="Email" value={created.employee.email} />
              <DataValue
                label="Privremena lozinka"
                value={created.temporaryPassword}
                sensitive
              />
            </dl>
          </Modal>
        ) : null}
        {actionMessage ? (
          <InfoMessage tone="success">
            <div className="flex items-center justify-between gap-3">
              <span>{actionMessage}</span>
              <SecondaryButton
                type="button"
                onClick={() => setActionMessage("")}
              >
                Sakrij
              </SecondaryButton>
            </div>
          </InfoMessage>
        ) : null}
        {!pendingAction ? <ErrorMessage error={error} /> : null}
        {pendingAction ? (
          <Modal title={actionConfirmation.title} onClose={closeActionModal}>
            <form className="space-y-4" onSubmit={submitAction}>
              <p className="text-sm text-slate-600">
                {actionConfirmation.description}
              </p>
              <ErrorMessage error={error} />
              <TextField
                label="MFA kod administratora (6 cifara)"
                type="text"
                inputMode="numeric"
                autoComplete="one-time-code"
                pattern="[0-9]{6}"
                maxLength={6}
                required
                value={actionCode}
                onChange={(event) =>
                  setActionCode(event.target.value.replace(/\D/g, "").slice(0, 6))
                }
              />
              <div className="flex flex-wrap gap-3">
                <PrimaryButton
                  type="submit"
                  disabled={busy || actionCode.length !== 6}
                >
                  {busy ? "Obrada…" : actionConfirmation.confirmLabel}
                </PrimaryButton>
                <SecondaryButton
                  type="button"
                  disabled={busy}
                  onClick={closeActionModal}
                >
                  Otkaži
                </SecondaryButton>
              </div>
            </form>
          </Modal>
        ) : null}

        <form
          className="space-y-5 rounded-xl border border-slate-200 bg-white p-4 sm:p-5"
          onSubmit={submitCreate}
        >
          <h3 className="font-semibold text-slate-900">
            Registracija zaposlenog
          </h3>
          {EMPLOYEE_SECTIONS.map((section) => (
            <fieldset
              key={section.title}
              className="rounded-xl border border-slate-200 p-4"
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
                    value={employee[field.name]}
                    onChange={(event) =>
                      setEmployee((current) => ({
                        ...current,
                        [field.name]: event.target.value,
                      }))
                    }
                  />
                ))}
                {section.title === "Kontakt i dokument" ? (
                  <SelectField
                    label="Tip dokumenta"
                    name="identificationDocumentType"
                    required
                    value={employee.identificationDocumentType}
                    onChange={(event) =>
                      setEmployee((current) => ({
                        ...current,
                        identificationDocumentType: event.target.value,
                      }))
                    }
                  >
                    <option value="IDENTITY_CARD">Lična karta</option>
                    <option value="PASSPORT">Pasoš</option>
                  </SelectField>
                ) : null}
              </div>
            </fieldset>
          ))}
          <TextField
            label="MFA kod administratora (6 cifara)"
            type="text"
            inputMode="numeric"
            autoComplete="one-time-code"
            pattern="[0-9]{6}"
            maxLength={6}
            required
            value={createCode}
            onChange={(event) =>
              setCreateCode(event.target.value.replace(/\D/g, "").slice(0, 6))
            }
          />
          <div className="pt-1">
            <PrimaryButton
              type="submit"
              disabled={busy || createCode.length !== 6}
            >
              {busy ? "Kreiranje…" : "Kreiraj nalog"}
            </PrimaryButton>
          </div>
        </form>

        <section className="rounded-xl border border-slate-200 bg-white p-4">
          <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
            <h3 className="font-semibold text-slate-900">Zaposleni</h3>
            <SecondaryButton
              type="button"
              disabled={loading}
              onClick={refreshEmployees}
            >
              Osveži listu
            </SecondaryButton>
          </div>
          {loading ? (
            <p className="text-sm text-slate-600">Učitavanje liste…</p>
          ) : null}
          {!loading && loaded && employees.length === 0 ? (
            <p className="text-sm text-slate-600">Nema zaposlenih za prikaz.</p>
          ) : null}
          {employees.length > 0 ? (
            <div className="overflow-x-auto">
              <table className="w-full min-w-[760px] border-collapse text-left text-sm">
                <thead>
                  <tr className="border-b border-slate-200 text-xs uppercase tracking-wide text-slate-500">
                    <th className="px-2 py-3">Zaposleni</th>
                    <th className="px-2 py-3">Status / MFA</th>
                    <th className="px-2 py-3">Poslednja prijava</th>
                    <th className="px-2 py-3">Radnje</th>
                  </tr>
                </thead>
                <tbody>
                  {employees.map((item) => (
                    <tr
                      key={item.id}
                      className="border-b border-slate-100 align-top"
                    >
                      <td className="px-2 py-3">
                        <div className="font-medium text-slate-900">
                          {item.fullName}
                        </div>
                        <div className="text-slate-600">{item.email}</div>
                        <div className="mt-1 text-xs text-slate-500">
                          {item.role}
                        </div>
                      </td>
                      <td className="px-2 py-3">
                        <div>
                          {item.status === "ACTIVE" ? "Aktivan" : "Neaktivan"}
                        </div>
                        <div className="text-slate-600">
                          MFA: {item.mfaEnabled ? "podešen" : "nije podešen"}
                        </div>
                        {item.mustChangePassword ? (
                          <div className="text-amber-700">
                            Čeka promenu lozinke
                          </div>
                        ) : null}
                      </td>
                      <td className="px-2 py-3 text-slate-600">
                        {displayDate(item.lastLoginAt)}
                      </td>
                      <td className="px-2 py-3">
                        <div className="flex flex-wrap gap-2">
                          <SecondaryButton
                            type="button"
                            onClick={() => {
                              setCreated(null);
                              setActionCode("");
                              setError(null);
                              setPendingAction({
                                kind: "status",
                                active: item.status !== "ACTIVE",
                                label:
                                  item.status === "ACTIVE"
                                    ? "deaktivacija"
                                    : "aktivacija",
                                employee: item,
                              });
                            }}
                          >
                            {item.status === "ACTIVE"
                              ? "Deaktiviraj"
                              : "Aktiviraj"}
                          </SecondaryButton>
                          <SecondaryButton
                            type="button"
                            onClick={() => {
                              setCreated(null);
                              setActionCode("");
                              setError(null);
                              setPendingAction({
                                kind: "password",
                                label: "reset lozinke",
                                employee: item,
                              });
                            }}
                          >
                            Reset lozinke
                          </SecondaryButton>
                          <SecondaryButton
                            type="button"
                            onClick={() => {
                              setCreated(null);
                              setActionCode("");
                              setError(null);
                              setPendingAction({
                                kind: "mfa",
                                label: "reset MFA",
                                employee: item,
                              });
                            }}
                          >
                            Reset MFA
                          </SecondaryButton>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : null}
        </section>
      </div>
    </div>
  );
}
