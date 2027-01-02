import { useEffect, useState } from "react";
import { api } from "../api/client.js";

const stateLabels = {
  ACTIVE: "Active",
  INACTIVE: "Inactive",
  NOT_CONFIGURED: "Not configured",
};

export function PaymentMethodsSection() {
  const [methods, setMethods] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadAttempt, setLoadAttempt] = useState(0);
  const [loadError, setLoadError] = useState(null);
  const [actionError, setActionError] = useState(null);
  const [notice, setNotice] = useState(null);
  const [editingCode, setEditingCode] = useState(null);
  const [draft, setDraft] = useState({});
  const [activateAfterSave, setActivateAfterSave] = useState(true);
  const [fieldErrors, setFieldErrors] = useState({});
  const [pendingCode, setPendingCode] = useState(null);

  useEffect(() => {
    let mounted = true;
    api("/merchant/payment-methods")
      .then((data) => {
        if (mounted) setMethods(data);
      })
      .catch((error) => {
        if (mounted) setLoadError(error.message);
      })
      .finally(() => {
        if (mounted) setLoading(false);
      });
    return () => {
      mounted = false;
    };
  }, [loadAttempt]);

  function startEditing(method) {
    setEditingCode(method.code);
    setDraft({ ...method.config });
    setActivateAfterSave(
      method.state === "ACTIVE" || method.state === "NOT_CONFIGURED",
    );
    setFieldErrors({});
    setActionError(null);
    setNotice(null);
  }

  function stopEditing() {
    setEditingCode(null);
    setFieldErrors({});
    setActionError(null);
  }

  async function refreshMethods() {
    const data = await api("/merchant/payment-methods");
    setMethods(data);
  }

  async function saveConfiguration(event, method) {
    event.preventDefault();
    const errors = Object.fromEntries(
      method.fields
        .filter(
          (field) => field.required && !String(draft[field.name] ?? "").trim(),
        )
        .map((field) => [field.name, "This field is required."]),
    );
    setFieldErrors(errors);
    setActionError(null);
    setNotice(null);
    if (Object.keys(errors).length > 0) return;

    setPendingCode(method.code);
    try {
      await api(`/merchant/payment-methods/${method.code}/config`, {
        method: "PUT",
        body: { config: draft, activate: activateAfterSave },
      });
      await refreshMethods();
      setEditingCode(null);
      setNotice(`${method.name} settings saved.`);
    } catch (error) {
      setFieldErrors(error.errors ?? {});
      if (!error.errors || Object.keys(error.errors).length === 0)
        setActionError(error.message);
    } finally {
      setPendingCode(null);
    }
  }

  async function setMethodActive(method, active) {
    setPendingCode(method.code);
    setActionError(null);
    setNotice(null);
    try {
      await api(`/merchant/payment-methods/${method.code}/status`, {
        method: "PUT",
        body: { active },
      });
      await refreshMethods();
      setNotice(`${method.name} ${active ? "activated" : "deactivated"}.`);
    } catch (error) {
      setActionError(error.message);
    } finally {
      setPendingCode(null);
    }
  }

  return (
    <section className="space-y-5" aria-labelledby="payment-methods-title">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-sm font-semibold text-indigo-700">
            Merchant settings
          </p>
          <h2
            id="payment-methods-title"
            className="mt-1 text-2xl font-semibold tracking-tight text-slate-950"
          >
            Payment methods
          </h2>
          <p className="mt-2 max-w-2xl text-sm leading-6 text-slate-600">
            Configure how your customers can pay. Each method can have its own
            recipient details.
          </p>
        </div>
        <span className="inline-flex w-fit items-center gap-2 rounded-full border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-600">
          {loading
            ? "Loading status"
            : `${methods.filter((method) => method.state === "ACTIVE").length} active`}
        </span>
      </div>

      {actionError && (
        <p
          role="alert"
          className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800"
        >
          {actionError}
        </p>
      )}
      {notice && (
        <p
          role="status"
          className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800"
        >
          {notice}
        </p>
      )}

      {loading ? (
        <div
          className="rounded-2xl border border-slate-200 bg-white px-6 py-10 text-center text-sm text-slate-500 shadow-sm"
          role="status"
        >
          Loading payment methods…
        </div>
      ) : loadError ? (
        <div
          className="rounded-2xl border border-rose-200 bg-rose-50 px-6 py-5 text-sm text-rose-800"
          role="alert"
        >
          <p>{loadError}</p>
          <button
            type="button"
            onClick={() => {
              setLoading(true);
              setLoadError(null);
              setLoadAttempt((attempt) => attempt + 1);
            }}
            className="mt-3 font-semibold underline underline-offset-2"
          >
            Try again
          </button>
        </div>
      ) : methods.length === 0 ? (
        <div className="rounded-2xl border border-slate-200 bg-white px-6 py-10 text-center text-sm text-slate-600 shadow-sm">
          No payment methods are available right now.
        </div>
      ) : (
        <div className="grid gap-4 lg:grid-cols-2">
          {methods.map((method) => {
            const isEditing = editingCode === method.code;
            const isPending = pendingCode === method.code;
            const isBusy = pendingCode !== null;
            const isActive = method.state === "ACTIVE";

            return (
              <article
                key={method.code}
                className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm"
              >
                <div className="flex items-start gap-4 p-5 sm:p-6">
                  <span className="flex size-11 shrink-0 items-center justify-center rounded-xl bg-indigo-50 text-sm font-bold text-indigo-700">
                    {method.code.slice(0, 2)}
                  </span>
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="font-semibold text-slate-950">
                        {method.name}
                      </h3>
                      <span
                        className={`rounded-full px-2.5 py-1 text-xs font-semibold ${isActive ? "bg-emerald-50 text-emerald-700" : "bg-slate-100 text-slate-600"}`}
                      >
                        {stateLabels[method.state] ?? method.state}
                      </span>
                    </div>
                    <p className="mt-1 text-sm leading-5 text-slate-600">
                      Accept payments using {method.name}.
                    </p>
                    {!method.enabledGlobally && (
                      <p className="mt-2 text-xs font-medium text-amber-700">
                        Currently unavailable
                      </p>
                    )}
                  </div>
                </div>

                {isEditing ? (
                  <form
                    onSubmit={(event) => saveConfiguration(event, method)}
                    className="border-t border-slate-100 bg-slate-50/70 px-5 py-5 sm:px-6"
                  >
                    <div className="space-y-4">
                      {method.fields.map((field) => {
                        const commonProps = {
                          id: `${method.code}-${field.name}`,
                          name: field.name,
                          value: draft[field.name] ?? "",
                          required: field.required,
                          maxLength: field.maxLength || undefined,
                          disabled: isBusy,
                          onChange: (event) =>
                            setDraft((current) => ({
                              ...current,
                              [field.name]: event.target.value,
                            })),
                          "aria-invalid": Boolean(fieldErrors[field.name]),
                          "aria-describedby": fieldErrors[field.name]
                            ? `${method.code}-${field.name}-error`
                            : undefined,
                          className:
                            "mt-1 block w-full rounded-lg border border-slate-300 bg-white px-3 py-2.5 text-sm text-slate-900 outline-none transition placeholder:text-slate-400 focus:border-indigo-500 focus:ring-2 focus:ring-indigo-100 aria-invalid:border-rose-500",
                        };

                        return (
                          <div key={field.name}>
                            <label
                              htmlFor={commonProps.id}
                              className="block text-sm font-medium text-slate-700"
                            >
                              {field.label}
                              {field.required && (
                                <span className="text-rose-600"> *</span>
                              )}
                            </label>
                            {field.type === "textarea" ? (
                              <textarea {...commonProps} rows={3} />
                            ) : (
                              <input
                                {...commonProps}
                                type={field.type || "text"}
                              />
                            )}
                            {field.name === "accountNumber" && (
                              <p className="mt-1 text-xs text-slate-500">
                                Use the format 160-0000000012345-12.
                              </p>
                            )}
                            {field.name === "clientSecret" &&
                              method.state !== "NOT_CONFIGURED" && (
                                <p className="mt-1 text-xs text-slate-500">
                                  Leave blank to keep the existing client
                                  secret.
                                </p>
                              )}
                            {fieldErrors[field.name] && (
                              <p
                                id={`${method.code}-${field.name}-error`}
                                className="mt-1 text-sm text-rose-700"
                              >
                                {fieldErrors[field.name]}
                              </p>
                            )}
                          </div>
                        );
                      })}
                    </div>

                    {isActive ? (
                      <p className="mt-5 text-sm text-slate-600">
                        This method is active. Saving keeps it active.
                      </p>
                    ) : (
                      <label className="mt-5 flex items-start gap-3 text-sm text-slate-700">
                        <input
                          type="checkbox"
                          checked={activateAfterSave}
                          onChange={(event) =>
                            setActivateAfterSave(event.target.checked)
                          }
                          disabled={!method.enabledGlobally || isBusy}
                          className="mt-0.5 size-4 rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
                        />
                        <span>
                          Activate this method after saving
                          <span className="mt-0.5 block text-xs text-slate-500">
                            At least one payment method must remain active.
                          </span>
                        </span>
                      </label>
                    )}

                    <div className="mt-5 flex flex-wrap gap-3">
                      <button
                        type="submit"
                        disabled={isBusy || !method.enabledGlobally}
                        className="rounded-lg bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white shadow-sm transition hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600 disabled:cursor-not-allowed disabled:opacity-60"
                      >
                        {isPending ? "Saving…" : "Save settings"}
                      </button>
                      <button
                        type="button"
                        onClick={stopEditing}
                        disabled={isBusy}
                        className="rounded-lg border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-700 transition hover:bg-slate-50 disabled:opacity-60"
                      >
                        Cancel
                      </button>
                    </div>
                  </form>
                ) : (
                  <div className="flex flex-wrap items-center gap-3 border-t border-slate-100 bg-slate-50/70 px-5 py-4 sm:px-6">
                    <button
                      type="button"
                      onClick={() => startEditing(method)}
                      disabled={isBusy || !method.enabledGlobally}
                      className="rounded-lg border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-700 transition hover:border-slate-400 hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60"
                    >
                      {method.state === "NOT_CONFIGURED"
                        ? "Configure"
                        : "Edit settings"}
                    </button>
                    {method.state !== "NOT_CONFIGURED" && (
                      <button
                        type="button"
                        onClick={() => setMethodActive(method, !isActive)}
                        disabled={
                          isBusy ||
                          (!isActive && !method.enabledGlobally) ||
                          (isActive && !method.canDeactivate)
                        }
                        title={
                          isActive && !method.canDeactivate
                            ? "At least one payment method must remain active."
                            : undefined
                        }
                        className={`rounded-lg px-4 py-2.5 text-sm font-semibold transition disabled:cursor-not-allowed disabled:opacity-50 ${isActive ? "text-rose-700 hover:bg-rose-50" : "text-indigo-700 hover:bg-indigo-50"}`}
                      >
                        {isPending
                          ? "Updating…"
                          : isActive
                            ? "Deactivate"
                            : "Activate"}
                      </button>
                    )}
                    {isActive && !method.canDeactivate && (
                      <p className="basis-full text-xs text-slate-500">
                        This is your only active method and cannot be
                        deactivated.
                      </p>
                    )}
                  </div>
                )}
              </article>
            );
          })}
        </div>
      )}
    </section>
  );
}
