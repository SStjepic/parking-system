import { useEffect, useState } from "react";
import { publicPaymentApi } from "../api/client.js";

const STATUS_DETAILS = {
  CREATED: {
    label: "Awaiting payment method",
    message:
      "Choose one of the payment methods available for this transaction.",
    colors: "border-indigo-200 bg-indigo-50 text-indigo-900",
    icon: "○",
  },
  PENDING: {
    label: "Payment processing",
    message:
      "Your payment method was submitted. Waiting for the payment provider to confirm the result.",
    colors: "border-amber-200 bg-amber-50 text-amber-900",
    icon: "…",
  },
  SUCCESS: {
    label: "Payment successful",
    message: "The payment has been completed successfully.",
    colors: "border-emerald-200 bg-emerald-50 text-emerald-900",
    icon: "✓",
  },
  FAILED: {
    label: "Payment declined",
    message:
      "The payment could not be completed. Contact the merchant if you need help.",
    colors: "border-rose-200 bg-rose-50 text-rose-900",
    icon: "!",
  },
  ERROR: {
    label: "Payment error",
    message: "An unexpected error occurred while processing this payment.",
    colors: "border-rose-200 bg-rose-50 text-rose-900",
    icon: "!",
  },
  EXPIRED: {
    label: "Payment link expired",
    message:
      "This payment link is no longer active. Return to the merchant to start again.",
    colors: "border-slate-200 bg-slate-100 text-slate-800",
    icon: "–",
  },
};

export function PublicPaymentPage({ token }) {
  const [page, setPage] = useState(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);
  const [loadAttempt, setLoadAttempt] = useState(0);
  const [selectedMethod, setSelectedMethod] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState(null);
  const [statusInfo, setStatusInfo] = useState(null);
  const [statusError, setStatusError] = useState(null);
  const [nextPaymentUrl, setNextPaymentUrl] = useState(null);
  const [providerQuote, setProviderQuote] = useState(null);
  const [autoRedirect, setAutoRedirect] = useState(true);
  const [paypalActionAttempt, setPaypalActionAttempt] = useState(0);
  const [paypalActionError, setPaypalActionError] = useState(null);
  const [paypalActionPending, setPaypalActionPending] = useState(false);
  const [paypalActionComplete, setPaypalActionComplete] = useState(false);
  const paypalOrderId = new URLSearchParams(window.location.search).get(
    "token",
  );
  const isPaypalCancellation =
    new URLSearchParams(window.location.search).get("paypal") === "cancel";
  const paypalActionInProgress = Boolean(
    token && paypalOrderId && !paypalActionComplete && !paypalActionError,
  );

  useEffect(() => {
    if (!token) return undefined;

    let active = true;

    publicPaymentApi(token)
      .then((response) => {
        if (active) setPage(response);
      })
      .catch((error) => {
        if (active) setLoadError(error.message);
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, [token, loadAttempt]);

  function retryPage() {
    setLoading(true);
    setLoadError(null);
    setPage(null);
    setStatusInfo(null);
    setStatusError(null);
    setSubmitError(null);
    setNextPaymentUrl(null);
    setProviderQuote(null);
    setLoadAttempt((attempt) => attempt + 1);
  }

  function retryPaypalAction() {
    setPaypalActionError(null);
    setPaypalActionPending(false);
    setPaypalActionComplete(false);
    setPaypalActionAttempt((attempt) => attempt + 1);
  }

  useEffect(() => {
    if (!token || !paypalOrderId) return undefined;

    let active = true;
    publicPaymentApi(
      token,
      isPaypalCancellation ? "/paypal/cancel" : "/paypal/return",
      {
        method: "POST",
        body: { orderId: paypalOrderId },
      },
    )
      .then((response) => {
        if (!active) return;
        setStatusInfo(response);
        setPaypalActionComplete(true);
        setPaypalActionPending(!response.finished);
        setPage(
          (current) =>
            current && {
              ...current,
              status: response.status,
              methods: response.status === "CREATED" ? current.methods : [],
            },
        );
        if (response.finished) {
          window.history.replaceState({}, "", window.location.pathname);
        }
      })
      .catch((error) => {
        if (active) setPaypalActionError(error.message);
      });

    return () => {
      active = false;
    };
  }, [token, paypalOrderId, isPaypalCancellation, paypalActionAttempt]);

  const paymentStatus = page?.status;
  useEffect(() => {
    if (!paymentStatus) return undefined;

    let active = true;
    let timeoutId;

    async function checkStatus() {
      try {
        const response = await publicPaymentApi(token, "/status");
        if (!active) return;

        setStatusInfo(response);
        setStatusError(null);
        if (response.status !== paymentStatus) {
          setPage(
            (current) =>
              current && {
                ...current,
                status: response.status,
                methods: response.status === "CREATED" ? current.methods : [],
              },
          );
          if (response.status !== "CREATED") setSelectedMethod("");
        }

        if (!response.finished)
          timeoutId = window.setTimeout(checkStatus, 4000);
      } catch {
        if (!active) return;
        setStatusError(
          "We can’t refresh the payment status right now. Retrying automatically…",
        );
        timeoutId = window.setTimeout(checkStatus, 5000);
      }
    }

    checkStatus();
    return () => {
      active = false;
      window.clearTimeout(timeoutId);
    };
  }, [token, paymentStatus]);

  async function submitMethod(event, method = selectedMethod) {
    event.preventDefault();
    if (!method || submitting) return;

    setSubmitting(true);
    setSubmitError(null);
    setNextPaymentUrl(null);
    setProviderQuote(null);
    try {
      const response = await publicPaymentApi(token, "/select-method", {
        method: "POST",
        body: { method },
      });
      setSelectedMethod(response.method ?? method);
      setPage(
        (current) =>
          current && {
            ...current,
            status: response.status,
            methods: [],
            selectedMethod: response.method ?? method,
          },
      );
      setStatusInfo(null);
      const redirectUrl = safeHttpUrl(response.redirectUrl);
      setNextPaymentUrl(redirectUrl);
      const hasProviderQuote =
        response.providerAmount && response.providerCurrency;
      setProviderQuote(
        hasProviderQuote
          ? {
              amount: response.providerAmount,
              currency: response.providerCurrency,
            }
          : null,
      );
      setAutoRedirect(
        !hasProviderQuote || (response.method ?? method) === "PAYPAL",
      );
      if (response.redirectUrl && !redirectUrl) {
        setSubmitError(
          "The payment provider returned an invalid next-step link. Please contact the merchant.",
        );
      }
    } catch (error) {
      setSubmitError(error.message);
      if (error.status === 409 || error.status === 410) {
        retryPage();
      }
    } finally {
      setSubmitting(false);
    }
  }

  useEffect(() => {
    if (nextPaymentUrl && autoRedirect) {
      window.location.assign(nextPaymentUrl);
    }
  }, [nextPaymentUrl, autoRedirect]);

  if (!token) {
    return (
      <PaymentShell>
        <UnavailableState message="This payment link is incomplete or invalid." />
      </PaymentShell>
    );
  }

  if (loading) {
    return (
      <PaymentShell>
        <LoadingState />
      </PaymentShell>
    );
  }

  if (loadError || !page) {
    return (
      <PaymentShell>
        <UnavailableState
          message={
            loadError ??
            "We couldn’t load the payment details. The link may be invalid or expired."
          }
          onRetry={retryPage}
        />
      </PaymentShell>
    );
  }

  const currentStatus = statusInfo?.status ?? page.status;
  const status = STATUS_DETAILS[currentStatus] ?? STATUS_DETAILS.CREATED;
  const returnUrl = safeHttpUrl(statusInfo?.redirectUrl);
  const canChooseMethod = page.status === "CREATED" && page.methods?.length > 0;

  return (
    <PaymentShell>
      <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
        <div className="border-b border-slate-100 px-6 py-6 sm:px-9 sm:py-8">
          <p className="text-sm font-semibold text-indigo-700">
            Payment request
          </p>
          <h1 className="mt-2 text-2xl font-semibold tracking-tight text-slate-950 sm:text-3xl">
            Complete your payment
          </h1>
          <p className="mt-2 text-sm leading-6 text-slate-600">
            You’re paying{" "}
            <span className="font-semibold text-slate-900">
              {page.merchantName}
            </span>
            .
          </p>
        </div>

        <div className="grid lg:grid-cols-[minmax(0,1.35fr)_minmax(280px,0.75fr)]">
          <main className="space-y-6 p-6 sm:p-9">
            <section aria-labelledby="payment-method-title">
              <div className="mb-4">
                <h2
                  id="payment-method-title"
                  className="text-lg font-semibold tracking-tight text-slate-900"
                >
                  Choose a payment method
                </h2>
                <p className="mt-1 text-sm text-slate-600">
                  Select an available option to continue.
                </p>
              </div>

              {canChooseMethod ? (
                <form onSubmit={submitMethod}>
                  <fieldset disabled={submitting}>
                    <legend className="sr-only">
                      Available payment methods
                    </legend>
                    <div className="space-y-3">
                      {page.methods.map((method) => (
                        <label
                          key={method.code}
                          className={`flex cursor-pointer items-center gap-4 rounded-xl border p-4 transition focus-within:ring-2 focus-within:ring-indigo-200 ${
                            selectedMethod === method.code
                              ? "border-indigo-500 bg-indigo-50/60"
                              : "border-slate-200 bg-white hover:border-slate-300 hover:bg-slate-50"
                          }`}
                        >
                          <input
                            type="radio"
                            name="paymentMethod"
                            value={method.code}
                            checked={selectedMethod === method.code}
                            onChange={() => {
                              setSelectedMethod(method.code);
                              setSubmitError(null);
                            }}
                            className="size-4 accent-indigo-600"
                          />
                          <span
                            className="flex size-11 shrink-0 items-center justify-center rounded-lg bg-white text-sm font-bold text-indigo-700 shadow-sm ring-1 ring-slate-200"
                            aria-hidden="true"
                          >
                            {method.code.slice(0, 2)}
                          </span>
                          <span className="min-w-0 flex-1">
                            <span className="block font-semibold text-slate-900">
                              {method.name}
                            </span>
                            <span className="mt-0.5 block text-xs text-slate-500">
                              Continue securely with this method
                            </span>
                          </span>
                          <span className="sr-only">{method.code}</span>
                        </label>
                      ))}
                    </div>
                  </fieldset>

                  {submitError && (
                    <p
                      role="alert"
                      className="mt-4 rounded-lg border border-rose-200 bg-rose-50 px-3.5 py-3 text-sm text-rose-800"
                    >
                      {submitError}
                    </p>
                  )}

                  <button
                    type="submit"
                    disabled={!selectedMethod || submitting}
                    className="mt-5 inline-flex w-full items-center justify-center gap-2 rounded-lg bg-indigo-600 px-5 py-3 text-sm font-semibold text-white shadow-sm transition hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600 disabled:cursor-not-allowed disabled:opacity-50"
                  >
                    {submitting
                      ? "Submitting selection…"
                      : "Continue to payment"}
                    {!submitting && <span aria-hidden="true">→</span>}
                  </button>
                </form>
              ) : page.status === "CREATED" ? (
                <p className="rounded-xl border border-slate-200 bg-slate-50 px-4 py-4 text-sm leading-6 text-slate-600">
                  No payment methods are currently available. Contact{" "}
                  {page.merchantName} for assistance.
                </p>
              ) : (
                <div
                  className={`rounded-xl border p-4 ${status.colors}`}
                  aria-live="polite"
                >
                  <div className="flex items-start gap-3">
                    <span
                      className="flex size-7 shrink-0 items-center justify-center rounded-full bg-white/70 font-semibold"
                      aria-hidden="true"
                    >
                      {status.icon}
                    </span>
                    <div>
                      <p className="font-semibold">{status.label}</p>
                      <p className="mt-1 text-sm leading-6 opacity-90">
                        {status.message}
                      </p>
                    </div>
                  </div>
                </div>
              )}

              {submitError && !canChooseMethod && (
                <p role="alert" className="mt-4 text-sm text-rose-700">
                  {submitError}
                </p>
              )}
              {currentStatus === "PENDING" && page.selectedMethod && (
                <button
                  type="button"
                  disabled={submitting}
                  onClick={(event) => submitMethod(event, page.selectedMethod)}
                  className="rounded-lg bg-indigo-600 px-4 py-2 font-semibold text-white disabled:opacity-50"
                >
                  Continue existing payment
                </button>
              )}
              {statusError && (
                <p role="status" className="mt-4 text-sm text-amber-800">
                  {statusError}
                </p>
              )}

              {paypalActionInProgress && (
                <p role="status" className="mt-4 text-sm text-indigo-700">
                  Confirming your PayPal payment…
                </p>
              )}
              {paypalActionPending && (
                <div className="mt-4 rounded-lg border border-amber-200 bg-amber-50 px-3.5 py-3 text-sm text-amber-900">
                  <p role="status">PayPal has not confirmed the capture yet.</p>
                  <button
                    type="button"
                    onClick={retryPaypalAction}
                    className="mt-2 font-semibold underline underline-offset-2"
                  >
                    Check PayPal again
                  </button>
                </div>
              )}
              {paypalActionError && (
                <div className="mt-4 rounded-lg border border-rose-200 bg-rose-50 px-3.5 py-3 text-sm text-rose-800">
                  <p role="alert">{paypalActionError}</p>
                  <button
                    type="button"
                    onClick={retryPaypalAction}
                    className="mt-2 font-semibold underline underline-offset-2"
                  >
                    Retry PayPal confirmation
                  </button>
                </div>
              )}

              {nextPaymentUrl && providerQuote && (
                <div className="mt-4 rounded-xl border border-indigo-200 bg-indigo-50 px-4 py-4">
                  <p className="text-sm font-semibold text-indigo-950">
                    PayPal order amount: {providerQuote.amount}{" "}
                    {providerQuote.currency}
                  </p>
                  <p className="mt-1 text-xs leading-5 text-indigo-800">
                    Converted from {page.amount} {page.currency} using the
                    current indicative Bank exchange rate.
                  </p>
                  <a
                    href={nextPaymentUrl}
                    className="mt-3 inline-flex w-full items-center justify-center gap-2 rounded-lg bg-indigo-600 px-5 py-3 text-sm font-semibold text-white transition hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600"
                  >
                    Continue to PayPal <span aria-hidden="true">→</span>
                  </a>
                </div>
              )}
              {nextPaymentUrl && !providerQuote && (
                <a
                  href={nextPaymentUrl}
                  className="mt-4 inline-flex w-full items-center justify-center gap-2 rounded-lg bg-indigo-600 px-5 py-3 text-sm font-semibold text-white transition hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600"
                >
                  Continue to payment provider <span aria-hidden="true">→</span>
                </a>
              )}
              {returnUrl && statusInfo?.finished && (
                <a
                  href={returnUrl}
                  className="mt-4 inline-flex w-full items-center justify-center gap-2 rounded-lg border border-slate-300 bg-white px-5 py-3 text-sm font-semibold text-slate-700 transition hover:bg-slate-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600"
                >
                  Return to {page.merchantName}{" "}
                  <span aria-hidden="true">→</span>
                </a>
              )}
            </section>
          </main>

          <aside
            className="border-t border-slate-100 bg-slate-50/70 p-6 sm:p-9 lg:border-l lg:border-t-0"
            aria-labelledby="order-summary-title"
          >
            <h2
              id="order-summary-title"
              className="text-xs font-semibold uppercase tracking-[0.16em] text-slate-500"
            >
              Order summary
            </h2>
            <div className="mt-5 border-b border-slate-200 pb-5">
              <p className="text-sm text-slate-600">Paying</p>
              <p className="mt-1 break-words font-semibold text-slate-900">
                {page.merchantName}
              </p>
            </div>
            <div className="flex items-end justify-between gap-4 py-5">
              <span className="text-sm text-slate-600">Total</span>
              <span className="text-right text-2xl font-semibold tracking-tight text-slate-950">
                {page.amount} <span className="text-base">{page.currency}</span>
              </span>
            </div>
            {page.expiresAt && (
              <div className="border-t border-slate-200 pt-5">
                <p className="text-xs font-medium text-slate-500">
                  Payment link expires
                </p>
                <p className="mt-1 text-sm font-medium text-slate-800">
                  {formatDate(page.expiresAt)}
                </p>
              </div>
            )}
            <div className="mt-6 flex items-start gap-2.5 text-xs leading-5 text-slate-500">
              <LockIcon />
              <p>
                Your payment request is linked to a private, one-time payment
                token. You can reopen this page to check your payment.
              </p>
            </div>
          </aside>
        </div>
      </div>

      <p className="mt-5 text-center text-xs text-slate-500">
        Payment processing provided by PSP
      </p>
    </PaymentShell>
  );
}

function PaymentShell({ children }) {
  return (
    <div className="min-h-screen bg-slate-50 px-4 py-8 text-slate-900 sm:px-6 sm:py-12">
      <div className="mx-auto max-w-5xl">
        <header className="mb-7 flex items-center justify-between">
          <a
            href="/"
            className="flex items-center gap-2.5 text-sm font-semibold tracking-tight text-slate-900"
          >
            <span className="flex size-9 items-center justify-center rounded-xl bg-indigo-600 text-sm font-bold text-white">
              P
            </span>
            Payment Service Provider
          </a>
          <span className="inline-flex items-center gap-2 rounded-full border border-emerald-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-600">
            <LockIcon /> Secure checkout
          </span>
        </header>
        {children}
      </div>
    </div>
  );
}

function LoadingState() {
  return (
    <section
      className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm"
      aria-live="polite"
    >
      <div className="flex items-center gap-3">
        <span
          className="size-5 animate-spin rounded-full border-2 border-indigo-200 border-t-indigo-600"
          aria-hidden="true"
        />
        <p className="text-sm text-slate-600">Loading payment details…</p>
      </div>
    </section>
  );
}

function UnavailableState({ message, onRetry }) {
  return (
    <section
      className="rounded-2xl border border-slate-200 bg-white p-7 shadow-sm sm:p-9"
      aria-labelledby="payment-unavailable-title"
    >
      <div
        className="flex size-12 items-center justify-center rounded-full bg-rose-50 text-xl font-semibold text-rose-700"
        aria-hidden="true"
      >
        !
      </div>
      <h1
        id="payment-unavailable-title"
        className="mt-5 text-2xl font-semibold tracking-tight text-slate-950"
      >
        Payment link unavailable
      </h1>
      <p role="alert" className="mt-2 text-sm leading-6 text-slate-600">
        {message}
      </p>
      {onRetry && (
        <button
          type="button"
          onClick={onRetry}
          className="mt-6 rounded-lg bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-indigo-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600"
        >
          Try again
        </button>
      )}
    </section>
  );
}

function LockIcon() {
  return (
    <svg
      viewBox="0 0 20 20"
      fill="none"
      className="mt-0.5 size-4 shrink-0"
      stroke="currentColor"
      strokeWidth="1.5"
      aria-hidden="true"
    >
      <rect x="3.5" y="8" width="13" height="9" rx="2" />
      <path
        d="M6.5 8V5.5a3.5 3.5 0 0 1 7 0V8M10 11.5v2"
        strokeLinecap="round"
      />
    </svg>
  );
}

function safeHttpUrl(value) {
  if (!value) return null;
  try {
    const url = new URL(value);
    return url.protocol === "https:" || url.protocol === "http:"
      ? url.href
      : null;
  } catch {
    return null;
  }
}

function formatDate(value) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(date);
}
