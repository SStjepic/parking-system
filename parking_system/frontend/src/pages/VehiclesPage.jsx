import { useCallback, useEffect, useState } from "react";
import { api } from "../api/client.js";
import { ConfirmDialog } from "../components/ConfirmDialog.jsx";
import { FormField } from "../components/FormField.jsx";

export function VehiclesPage() {
  const [vehicles, setVehicles] = useState(null);
  const [loadError, setLoadError] = useState(null);
  const [plate, setPlate] = useState("");
  const [name, setName] = useState("");
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [toDelete, setToDelete] = useState(null);
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState(null);

  const reload = useCallback(
    () =>
      api("/vehicles").then(
        (list) => {
          setVehicles(list);
          setLoadError(null);
        },
        (error) => setLoadError(error.message),
      ),
    [],
  );

  useEffect(() => {
    reload();
  }, [reload]);

  async function handleAdd(event) {
    event.preventDefault();
    setSubmitting(true);
    setErrors({});
    setMessage(null);
    try {
      await api("/vehicles", { method: "POST", body: { licensePlate: plate, name } });
      setPlate("");
      setName("");
      await reload();
    } catch (error) {
      setErrors(error.errors ?? {});
      if (!error.errors || Object.keys(error.errors).length === 0) setMessage(error.message);
    } finally {
      setSubmitting(false);
    }
  }

  function openDelete(vehicle) {
    setDeleteError(null);
    setToDelete(vehicle);
  }

  async function confirmDelete() {
    setDeleting(true);
    setDeleteError(null);
    try {
      await api(`/vehicles/${toDelete.id}`, { method: "DELETE" });
      setToDelete(null);
      await reload();
    } catch (error) {
      setDeleteError(error.message);
    } finally {
      setDeleting(false);
    }
  }

  return (
    <section className="space-y-6">
      <h1 className="text-2xl font-semibold">Vozila</h1>

      <form onSubmit={handleAdd} noValidate className="space-y-4 rounded bg-white p-4 shadow">
        <h2 className="font-semibold">Dodaj vozilo</h2>
        {message && <p className="text-sm text-red-600">{message}</p>}
        <div className="grid gap-4 sm:grid-cols-2">
          <FormField
            label="Registarska oznaka"
            value={plate}
            onChange={(e) => setPlate(e.target.value)}
            error={errors.licensePlate}
            autoComplete="off"
            required
          />
          <FormField
            label="Naziv (opciono)"
            value={name}
            onChange={(e) => setName(e.target.value)}
            error={errors.name}
            autoComplete="off"
          />
        </div>
        <button
          type="submit"
          disabled={submitting}
          className="rounded bg-slate-900 px-3 py-2 text-white disabled:opacity-50"
        >
          Dodaj
        </button>
      </form>

      {loadError && <p className="text-sm text-red-600">{loadError}</p>}
      {vehicles?.length === 0 && <p className="text-slate-600">Još nemate vozila.</p>}
      {vehicles?.length > 0 && (
        <ul className="divide-y divide-slate-200 rounded bg-white shadow">
          {vehicles.map((vehicle) => (
            <li key={vehicle.id} className="flex items-center gap-4 px-4 py-3">
              <span className="font-mono font-semibold">{vehicle.licensePlate}</span>
              {vehicle.name && <span className="text-slate-600">{vehicle.name}</span>}
              <button
                type="button"
                onClick={() => openDelete(vehicle)}
                className="ml-auto rounded border border-slate-300 px-3 py-1 text-sm hover:bg-slate-100"
              >
                Obriši
              </button>
            </li>
          ))}
        </ul>
      )}

      <ConfirmDialog
        open={toDelete !== null}
        title={toDelete ? `Obrisati ${toDelete.licensePlate}?` : ""}
        message="Prethodna parkiranja zadržavaju ovo vozilo, a registarsku oznaku možete kasnije ponovo dodati."
        confirmLabel="Obriši"
        onConfirm={confirmDelete}
        onCancel={() => setToDelete(null)}
        busy={deleting}
        error={deleteError}
      />
    </section>
  );
}
