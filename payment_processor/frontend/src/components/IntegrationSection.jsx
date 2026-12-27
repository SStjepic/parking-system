import { useEffect, useState } from "react";
import { api } from "../api/client.js";

const urlFields = [
  {
    name: "successUrl",
    label: "Payment success URL",
    description: "Where customers return after a successful payment.",
  },
  {
    name: "failedUrl",
    label: "Payment failed URL",
    description: "Where customers return when their payment is declined or fails.",
  },
  {
    name: "errorUrl",
    label: "Payment error URL",
    description: "Where customers return if an unexpected payment error occurs.",
  },
  {
    name: "webhookUrl",
    label: "Webhook URL",
    description: "An endpoint on your server that receives payment updates.",
  },
];

export function IntegrationSection() {
  const [integration, setIntegration] = useState(null);
  const [urls, setUrls] = useState({});
  const [oneTimeSecrets, setOneTimeSecrets] = useState({});
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);
  const [loadAttempt, setLoadAttempt] = useState(0);
  const [fieldErrors, setFieldErrors] = useState({});
  const [actionError, setActionError] = useState(null);
  const [notice, setNotice] = useState(null);
  const [savingUrls, setSavingUrls] = useState(false);
  const [pendingCredential, setPendingCredential] = useState(null);
  const [copiedValue, setCopiedValue] = useState(null);

  useEffect(() => {
    let mounted = true;
    api("/merchant/integration")
      .then((data) => {
        if (!mounted) return;
        setIntegration(data);
        setUrls(data.urls ?? {});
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

  function changeUrl(name, value) {
    setUrls((current) => ({ ...current, [name]: value }));
    setFieldErrors((current) => ({ ...current, [name]: undefined }));
    setActionError(null);
    setNotice(null);
  }

  function retryLoad() {
    setLoadError(null);
    setLoading(true);
    setLoadAttempt((attempt) => attempt + 1);
  }

  async function saveUrls(event) {
    event.preventDefault();
    setFieldErrors({});
    setActionError(null);
    setNotice(null);
    setSavingUrls(true);

    const body = Object.fromEntries(
      urlFields.map(({ name }) => [name, String(urls[name] ?? "").trim()]),
    );

    try {
      const updated = await api("/merchant/integration/urls", {
        method: "PUT",
        body,
      });
      setIntegration(updated);
      setUrls(updated.urls ?? body);
      setNotice("Integration URLs saved successfully.");
    } catch (error) {
      setFieldErrors(error.errors ?? {});
      if (!error.errors || Object.keys(error.errors).length === 0) setActionError(error.message);
    } finally {
      setSavingUrls(false);
    }
  }

  async function regenerateCredential({ name, label, endpoint, secretProperty }) {
    if (integration?.[name]?.generated) {
      const confirmed = window.confirm(
        `Regenerating this ${label} immediately invalidates the current value. Continue?`,
      );
      if (!confirmed) return;
    }

    setPendingCredential(name);
    setActionError(null);
    setNotice(null);
    try {
      const generated = await api(endpoint, { method: "POST" });
      const value = generated[secretProperty];
      setOneTimeSecrets((current) => ({ ...current, [name]: value }));
      setIntegration((current) => ({
        ...current,
        [name]: {
          ...current[name],
          generated: true,
          hint: null,
          createdAt: generated.createdAt,
          lastUsedAt: null,
        },
      }));
      setNotice(`${label} generated. Copy and store it now; it will not be shown again.`);
    } catch (error) {
      setActionError(error.message);
    } finally {
      setPendingCredential(null);
    }
  }

  async function copyValue(label, value) {
    if (!value) return;
    try {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(value);
      } else {
        const temporaryInput = document.createElement("textarea");
        temporaryInput.value = value;
        temporaryInput.setAttribute("readonly", "");
        temporaryInput.style.position = "fixed";
        temporaryInput.style.opacity = "0";
        document.body.appendChild(temporaryInput);
        temporaryInput.select();
        const copied = document.execCommand("copy");
        temporaryInput.remove();
        if (!copied) throw new Error("Clipboard access is unavailable in this browser.");
      }
      setCopiedValue(label);
      window.setTimeout(() => setCopiedValue((current) => (current === label ? null : current)), 1800);
    } catch {
      setActionError("Could not copy to the clipboard. Select and copy the value manually.");
    }
  }

  if (loading) {
    return (
      <section className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm" aria-live="polite">
        <p className="text-sm text-slate-600">Loading integration settings…</p>
      </section>
    );
  }

  if (loadError) {
    return (
      <section className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm" aria-labelledby="integration-load-title">
        <h1 id="integration-load-title" className="text-xl font-semibold">Integration settings unavailable</h1>
        <p role="alert" className="mt-2 text-sm text-rose-700">{loadError}</p>
        <button
          type="button"
          onClick={retryLoad}
          className="mt-5 rounded-lg bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600"
        >
          Try again
        </button>
      </section>
    );
  }

  return (
    <section className="space-y-6" aria-labelledby="integration-title">
      <div className="flex flex-col gap-3 border-b border-slate-200 pb-6 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-sm font-semibold text-indigo-700">Merchant settings</p>
          <h1 id="integration-title" className="mt-2 text-3xl font-semibold tracking-tight text-slate-950">Integration</h1>
          <p className="mt-2 max-w-2xl text-sm leading-6 text-slate-600">
            Connect your website to the PSP, configure payment return URLs, and manage your integration credentials.
          </p>
        </div>
        <span className="inline-flex w-fit items-center gap-2 rounded-full border border-indigo-200 bg-indigo-50 px-3 py-1.5 text-xs font-semibold text-indigo-800">
          <span className="size-1.5 rounded-full bg-indigo-500" />
          Merchant integration
        </span>
      </div>

      {actionError && <p role="alert" className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800">{actionError}</p>}
      {notice && <p role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">{notice}</p>}

      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm" aria-labelledby="connection-details-title">
        <div className="border-b border-slate-100 px-6 py-5 sm:px-8">
          <p className="text-xs font-semibold uppercase tracking-[0.16em] text-slate-500">Connection details</p>
          <h2 id="connection-details-title" className="mt-1 text-lg font-semibold tracking-tight">Your PSP connection</h2>
          <p className="mt-1 text-sm text-slate-600">Use these values when configuring the PSP connection in your application.</p>
        </div>
        <div className="grid gap-5 p-6 sm:grid-cols-2 sm:p-8">
          <CopyableValue label="PSP base URL" value={integration.pspBaseUrl} copied={copiedValue === "PSP base URL"} onCopy={copyValue} />
          <CopyableValue label="Merchant ID" value={integration.merchantId} copied={copiedValue === "Merchant ID"} onCopy={copyValue} />
        </div>
      </section>

      <form onSubmit={saveUrls} className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
        <div className="border-b border-slate-100 px-6 py-5 sm:px-8">
          <p className="text-xs font-semibold uppercase tracking-[0.16em] text-slate-500">Redirects and notifications</p>
          <h2 className="mt-1 text-lg font-semibold tracking-tight">Your integration URLs</h2>
          <p className="mt-1 text-sm leading-6 text-slate-600">
            Enter all four endpoint URLs on your website. Use HTTPS in production; HTTP may be allowed in local development.
          </p>
        </div>
        <div className="grid gap-x-6 gap-y-5 px-6 py-6 sm:grid-cols-2 sm:px-8">
          {urlFields.map((field) => (
            <label key={field.name} className="block">
              <span className="text-sm font-medium text-slate-800">{field.label}</span>
              <div className="mt-1.5 flex items-center gap-1.5">
                <input
                  type="url"
                  name={field.name}
                  value={urls[field.name] ?? ""}
                  onChange={(event) => changeUrl(field.name, event.target.value)}
                  maxLength={2048}
                  required
                  placeholder="https://your-site.example.com/..."
                  aria-invalid={Boolean(fieldErrors[field.name])}
                  aria-describedby={`${field.name}-description${fieldErrors[field.name] ? ` ${field.name}-error` : ""}`}
                  className="block min-w-0 flex-1 rounded-lg border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 shadow-sm outline-none transition placeholder:text-slate-400 focus:border-indigo-500 focus:ring-2 focus:ring-indigo-100 aria-invalid:border-rose-500 aria-invalid:focus:ring-rose-100"
                />
                <CopyButton
                  label={field.label}
                  copied={copiedValue === field.label}
                  onClick={() => copyValue(field.label, urls[field.name])}
                  disabled={!urls[field.name]}
                />
              </div>
              <span id={`${field.name}-description`} className="mt-1.5 block text-xs leading-5 text-slate-500">{field.description}</span>
              {fieldErrors[field.name] && (
                <span id={`${field.name}-error`} className="mt-1 block text-sm text-rose-700">{fieldErrors[field.name]}</span>
              )}
            </label>
          ))}
        </div>
        <div className="flex flex-col gap-4 border-t border-slate-100 bg-slate-50/70 px-6 py-5 sm:flex-row sm:items-center sm:justify-between sm:px-8">
          <p className="max-w-xl text-xs leading-5 text-slate-500">URLs must have a host and cannot include fragments or embedded credentials.</p>
          <button
            type="submit"
            disabled={savingUrls}
            className="inline-flex items-center justify-center gap-2 rounded-lg bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white shadow-sm transition hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600 disabled:cursor-not-allowed disabled:opacity-60"
          >
            {savingUrls ? "Saving URLs…" : "Save URLs"}
            {!savingUrls && <span aria-hidden="true">→</span>}
          </button>
        </div>
      </form>

      <section className="space-y-4" aria-labelledby="credentials-title">
        <div>
          <p className="text-xs font-semibold uppercase tracking-[0.16em] text-slate-500">Access and verification</p>
          <h2 id="credentials-title" className="mt-1 text-lg font-semibold tracking-tight">Integration credentials</h2>
          <p className="mt-1 text-sm leading-6 text-slate-600">Keep these credentials private. Each full value is displayed only when it is generated.</p>
        </div>
        <div className="grid gap-4 lg:grid-cols-2">
          <CredentialCard
            label="API key"
            description="Identifies your merchant when your server creates payment requests."
            credential={integration.apiKey}
            secret={oneTimeSecrets.apiKey}
            copied={copiedValue === "API key"}
            onCopy={copyValue}
            onGenerate={() => regenerateCredential({
              name: "apiKey",
              label: "API key",
              endpoint: "/merchant/integration/api-key/regenerate",
              secretProperty: "apiKey",
            })}
            pending={pendingCredential === "apiKey"}
          />
          <CredentialCard
            label="Webhook signing secret"
            description="Use this secret to verify that incoming webhooks came from the PSP."
            credential={integration.webhookSecret}
            secret={oneTimeSecrets.webhookSecret}
            copied={copiedValue === "Webhook signing secret"}
            onCopy={copyValue}
            onGenerate={() => regenerateCredential({
              name: "webhookSecret",
              label: "webhook signing secret",
              endpoint: "/merchant/integration/webhook-secret/regenerate",
              secretProperty: "webhookSecret",
            })}
            pending={pendingCredential === "webhookSecret"}
          />
        </div>
      </section>
    </section>
  );
}

function CopyableValue({ label, value, copied, onCopy }) {
  return (
    <div className="min-w-0">
      <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">{label}</p>
      <div className="mt-2 flex min-w-0 items-center gap-2 rounded-lg border border-slate-200 bg-slate-50 p-2.5">
        <code className="min-w-0 flex-1 break-all text-sm text-slate-800">{value || "—"}</code>
        <CopyButton label={label} copied={copied} onClick={() => onCopy(label, value)} disabled={!value} />
      </div>
    </div>
  );
}

function CredentialCard({ label, description, credential, secret, copied, onCopy, onGenerate, pending }) {
  const generated = credential?.generated;
  const displayedValue = secret || credential?.hint || (generated ? "Generated — value not available" : "Not generated");

  return (
    <article className="flex h-full flex-col rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="font-semibold text-slate-900">{label}</h3>
          <p className="mt-1.5 text-sm leading-5 text-slate-600">{description}</p>
        </div>
        <span className={`shrink-0 rounded-full px-2.5 py-1 text-xs font-semibold ${generated ? "bg-emerald-50 text-emerald-700" : "bg-slate-100 text-slate-600"}`}>
          {generated ? "Generated" : "Not set up"}
        </span>
      </div>
      <div className="mt-5">
        <p className="text-xs font-medium text-slate-500">{secret ? "New value — copy it now" : generated ? "Masked value" : "Credential value"}</p>
        <div className="mt-1.5 flex min-w-0 items-center gap-2 rounded-lg border border-slate-200 bg-slate-50 p-2.5">
          <code className="min-w-0 flex-1 break-all text-xs leading-5 text-slate-800">{displayedValue}</code>
          <CopyButton
            label={label}
            copied={copied}
            onClick={() => onCopy(label, secret)}
            disabled={!secret}
          />
        </div>
      </div>
      <div className="mt-4 min-h-10 text-xs leading-5 text-slate-500">
        {credential?.createdAt && <p>Created {formatDate(credential.createdAt)}</p>}
        {credential?.lastUsedAt && <p>Last used {formatDate(credential.lastUsedAt)}</p>}
        {secret && <p className="mt-1 font-medium text-amber-700">This full credential will not be shown again after leaving this page.</p>}
        {generated && !secret && <p>To view the full credential again, regenerate it. The current value will stop working.</p>}
      </div>
      <button
        type="button"
        onClick={onGenerate}
        disabled={pending}
        className="mt-auto inline-flex w-full items-center justify-center gap-2 rounded-lg border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-700 transition hover:border-indigo-300 hover:bg-indigo-50 hover:text-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600 disabled:cursor-not-allowed disabled:opacity-60"
      >
        {pending ? "Generating…" : generated ? `Regenerate ${label}` : `Generate ${label}`}
      </button>
    </article>
  );
}

function CopyButton({ label, copied, onClick, disabled }) {
  return (
    <button
      type="button"
      aria-label={copied ? `${label} copied` : `Copy ${label}`}
      title={copied ? "Copied" : `Copy ${label}`}
      onClick={onClick}
      disabled={disabled}
      className="inline-flex size-9 shrink-0 items-center justify-center rounded-md text-slate-500 transition hover:bg-white hover:text-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600 disabled:cursor-not-allowed disabled:opacity-40"
    >
      {copied ? (
        <svg viewBox="0 0 24 24" fill="none" className="size-5" stroke="currentColor" strokeWidth="1.8" aria-hidden="true">
          <path d="m5 12 4 4L19 6" strokeLinecap="round" strokeLinejoin="round" />
        </svg>
      ) : (
        <svg viewBox="0 0 24 24" fill="none" className="size-5" stroke="currentColor" strokeWidth="1.7" aria-hidden="true">
          <rect x="8" y="8" width="12" height="12" rx="2" />
          <path d="M16 8V5a1 1 0 0 0-1-1H5a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h3" strokeLinecap="round" />
        </svg>
      )}
    </button>
  );
}

function formatDate(value) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" }).format(date);
}