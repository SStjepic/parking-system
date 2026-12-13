import { useEffect, useId, useRef, useState } from "react";
import { shortenDisplayValue } from "../../lib/display.js";

const INPUT_CLASS =
  "mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 shadow-sm outline-none transition focus:border-blue-600 focus:ring-2 focus:ring-blue-100 disabled:bg-slate-100";

export function TextField({ label, hint, className = "", ...props }) {
  const id = useId();
  return (
    <label htmlFor={id} className={`block text-sm font-medium text-slate-700 ${className}`}>
      {label}
      <input id={id} className={INPUT_CLASS} {...props} />
      {hint ? <span className="mt-1 block text-xs font-normal text-slate-500">{hint}</span> : null}
    </label>
  );
}

export function SelectField({ label, children, className = "", ...props }) {
  const id = useId();
  return (
    <label htmlFor={id} className={`block text-sm font-medium text-slate-700 ${className}`}>
      {label}
      <select id={id} className={INPUT_CLASS} {...props}>
        {children}
      </select>
    </label>
  );
}

export function PrimaryButton({ children, className = "", ...props }) {
  return (
    <button
      className={`inline-flex min-h-10 items-center justify-center rounded-lg bg-blue-700 px-4 py-2 text-sm font-semibold text-white transition hover:bg-blue-800 focus:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-60 ${className}`}
      {...props}
    >
      {children}
    </button>
  );
}

export function SecondaryButton({ children, className = "", ...props }) {
  return (
    <button
      className={`inline-flex min-h-9 items-center justify-center rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm font-medium text-slate-700 transition hover:bg-slate-50 focus:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-60 ${className}`}
      {...props}
    >
      {children}
    </button>
  );
}

export function PageHeading({ title, description }) {
  return (
    <div className="mb-6">
      <h2 className="text-xl font-bold tracking-tight text-slate-900">{title}</h2>
      {description ? <p className="mt-1 text-sm text-slate-600">{description}</p> : null}
    </div>
  );
}

export function ErrorMessage({ error }) {
  if (!error) {
    return null;
  }
  const fields = Object.entries(error.fieldErrors ?? {});
  return (
    <div role="alert" className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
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

export function InfoMessage({ children, tone = "info" }) {
  const colors =
    tone === "success"
      ? "border-emerald-200 bg-emerald-50 text-emerald-900"
      : "border-blue-200 bg-blue-50 text-blue-900";
  return <div className={`rounded-lg border px-4 py-3 text-sm ${colors}`}>{children}</div>;
}

export function OneTimeReveal({ title, children, onHide }) {
  return (
    <section className="space-y-3 rounded-xl border border-amber-300 bg-amber-50 p-4" aria-label={title}>
      <div>
        <h3 className="font-semibold text-amber-950">{title}</h3>
        <p className="mt-1 text-sm text-amber-900">
          Prikazuje se jednom. Preuzmi podatke bezbedno, pa sakrij.
        </p>
      </div>
      <div className="space-y-2">{children}</div>
      <SecondaryButton type="button" onClick={onHide}>
        Sakrij jednokratne podatke
      </SecondaryButton>
    </section>
  );
}

export function Modal({ title, children, onClose }) {
  const dialogRef = useRef(null);
  const titleId = useId();

  useEffect(() => {
    const dialog = dialogRef.current;
    if (dialog && !dialog.open) {
      dialog.showModal();
    }
    return () => {
      if (dialog?.open) {
        dialog.close();
      }
    };
  }, []);

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby={titleId}
      className="fixed left-1/2 top-1/2 m-0 max-h-[calc(100vh-2rem)] w-[calc(100%-2rem)] max-w-2xl -translate-x-1/2 -translate-y-1/2 rounded-2xl border border-slate-200 bg-white p-0 text-slate-900 shadow-2xl backdrop:bg-slate-950/50"
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      onClick={(event) => {
        if (event.target === event.currentTarget) {
          onClose();
        }
      }}
    >
      <div className="flex items-start justify-between gap-4 border-b border-slate-200 px-5 py-4 sm:px-6">
        <h2 id={titleId} className="text-lg font-semibold tracking-tight">{title}</h2>
        <button
          type="button"
          className="rounded-md px-2 py-1 text-slate-500 hover:bg-slate-100 hover:text-slate-900 focus:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2"
          aria-label="Zatvori prozor"
          onClick={onClose}
        >
          ×
        </button>
      </div>
      <div className="max-h-[70vh] overflow-y-auto px-5 py-5 sm:px-6">{children}</div>
      <div className="flex justify-end border-t border-slate-200 px-5 py-4 sm:px-6">
        <SecondaryButton type="button" onClick={onClose}>Zatvori</SecondaryButton>
      </div>
    </dialog>
  );
}

export function DataValue({ label, value, sensitive = false, compact = false }) {
  const [copied, setCopied] = useState(false);
  const fullValue = value == null ? "—" : String(value);
  const shorten = compact && fullValue.length > 32;
  const displayValue = shorten ? shortenDisplayValue(fullValue) : fullValue;

  async function copyValue() {
    try {
      await globalThis.navigator.clipboard.writeText(fullValue);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  }

  return (
    <div className="min-w-0">
      <dt className="text-xs font-medium uppercase tracking-wide text-slate-500">{label}</dt>
      <dd
        className={`mt-1 break-all text-sm text-slate-900 ${sensitive ? "font-mono font-semibold" : ""}`}
        title={shorten ? fullValue : undefined}
      >
        {displayValue}
      </dd>
      {shorten ? (
        <button
          type="button"
          className="mt-1 rounded px-1 text-xs font-medium text-blue-700 hover:bg-blue-50 focus:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2"
          onClick={copyValue}
        >
          {copied ? "Kopirano" : "Kopiraj punu vrednost"}
        </button>
      ) : null}
    </div>
  );
}