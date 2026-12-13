import { useId, useState } from "react";
import { detectBrand } from "../lib/brands.js";
import {
  FIELD_ORDER,
  toPaymentRequest,
  validateCard,
} from "../lib/cardValidation.js";
import {
  formatExpiry,
  formatPan,
  formatSecurityCode,
} from "../lib/inputMasks.js";
import { fieldMessage, messages } from "../lib/messages.js";
import CardBrands from "./CardBrands.jsx";

const EMPTY = { pan: "", expiry: "", securityCode: "", cardHolderName: "" };

const MASKS = {
  pan: formatPan,
  expiry: formatExpiry,
  securityCode: formatSecurityCode,
  cardHolderName: (value) => value,
};

function inputClass(hasError) {
  return `mt-1 block w-full rounded-md border px-3 py-2 text-sm shadow-sm focus:outline-none focus:ring-2 ${
    hasError
      ? "border-red-400 focus:ring-red-400"
      : "border-slate-300 focus:ring-slate-900"
  }`;
}

function Field({ id, label, error, children }) {
  return (
    <div>
      <label htmlFor={id} className="block text-sm font-medium">
        {label}
      </label>
      {children}
      {error ? (
        <p id={`${id}-error`} className="mt-1 text-sm text-red-700">
          {error}
        </p>
      ) : null}
    </div>
  );
}

export default function CardForm({
  acceptedBrands,
  amountText,
  submitting,
  fieldErrors,
  notice,
  onSubmit,
}) {
  const uid = useId();
  const [card, setCard] = useState(EMPTY);
  const [touched, setTouched] = useState({});
  const [submitted, setSubmitted] = useState(false);
  const [shownAt] = useState(() => new Date());

  const brand = detectBrand(card.pan);
  const ids = {
    pan: `${uid}-pan`,
    expiry: `${uid}-expiry`,
    securityCode: `${uid}-code`,
    cardHolderName: `${uid}-name`,
  };

  const errors = validateCard(card, shownAt);
  const shownCode = (key) =>
    touched[key] || submitted ? errors[key] : undefined;
  const errorText = (key) => {
    const code = shownCode(key);
    return code ? fieldMessage(key, code) : null;
  };
  const describedBy = (key) =>
    shownCode(key) ? `${ids[key]}-error` : undefined;

  const banner =
    notice ?? (Object.keys(fieldErrors).length > 0 ? "invalid" : null);

  const update = (key) => (event) => {
    const value = MASKS[key](event.target.value);
    setCard((current) => ({ ...current, [key]: value }));
  };
  const touch = (key) => () =>
    setTouched((current) => ({ ...current, [key]: true }));

  const handleSubmit = (event) => {
    event.preventDefault();
    if (submitting) {
      return;
    }
    setSubmitted(true);
    const current = validateCard(card, new Date());
    const firstInvalid = FIELD_ORDER.find((key) => current[key]);
    if (firstInvalid) {
      document.getElementById(ids[firstInvalid])?.focus();
      return;
    }
    onSubmit(toPaymentRequest(card));
  };

  return (
    <form
      onSubmit={handleSubmit}
      noValidate
      className="space-y-4 rounded-lg border border-slate-200 bg-white p-5 shadow-sm"
    >
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-base font-semibold">{messages.form.title}</h2>
        <CardBrands accepted={acceptedBrands} active={brand} />
      </div>

      {banner ? (
        <p
          role="alert"
          className="rounded-md bg-red-50 px-3 py-2 text-sm text-red-700"
        >
          {messages.notices[banner]}
        </p>
      ) : null}

      <Field id={ids.pan} label={messages.form.pan} error={errorText("pan")}>
        <input
          id={ids.pan}
          name="cc-number"
          type="text"
          inputMode="numeric"
          autoComplete="cc-number"
          maxLength={23}
          placeholder="1234 5678 9012 3456"
          spellCheck={false}
          value={card.pan}
          onChange={update("pan")}
          onBlur={touch("pan")}
          aria-invalid={Boolean(shownCode("pan"))}
          aria-describedby={describedBy("pan")}
          className={inputClass(Boolean(shownCode("pan")))}
        />
      </Field>

      <div className="grid grid-cols-2 gap-4">
        <Field
          id={ids.expiry}
          label={messages.form.expiry}
          error={errorText("expiry")}
        >
          <input
            id={ids.expiry}
            name="cc-exp"
            type="text"
            inputMode="numeric"
            autoComplete="cc-exp"
            maxLength={7}
            placeholder="MM/YY"
            spellCheck={false}
            value={card.expiry}
            onChange={update("expiry")}
            onBlur={touch("expiry")}
            aria-invalid={Boolean(shownCode("expiry"))}
            aria-describedby={describedBy("expiry")}
            className={inputClass(Boolean(shownCode("expiry")))}
          />
        </Field>

        <Field
          id={ids.securityCode}
          label={messages.form.securityCode}
          error={errorText("securityCode")}
        >
          <input
            id={ids.securityCode}
            name="cc-csc"
            type="password"
            inputMode="numeric"
            autoComplete="cc-csc"
            maxLength={3}
            placeholder="•••"
            value={card.securityCode}
            onChange={update("securityCode")}
            onBlur={touch("securityCode")}
            aria-invalid={Boolean(shownCode("securityCode"))}
            aria-describedby={describedBy("securityCode")}
            className={inputClass(Boolean(shownCode("securityCode")))}
          />
        </Field>
      </div>

      <Field
        id={ids.cardHolderName}
        label={messages.form.holder}
        error={errorText("cardHolderName")}
      >
        <input
          id={ids.cardHolderName}
          name="cc-name"
          type="text"
          autoComplete="cc-name"
          maxLength={40}
          spellCheck={false}
          value={card.cardHolderName}
          onChange={update("cardHolderName")}
          onBlur={touch("cardHolderName")}
          aria-invalid={Boolean(shownCode("cardHolderName"))}
          aria-describedby={describedBy("cardHolderName")}
          className={`${inputClass(Boolean(shownCode("cardHolderName")))} uppercase`}
        />
      </Field>

      <button
        type="submit"
        disabled={submitting}
        className="w-full rounded-md bg-slate-900 px-4 py-2.5 text-sm font-semibold text-white hover:bg-slate-700 focus:outline-none focus:ring-2 focus:ring-slate-900 focus:ring-offset-2 disabled:cursor-not-allowed disabled:bg-slate-400"
      >
        {submitting
          ? messages.form.submitting
          : `${messages.form.pay} ${amountText}`}
      </button>
    </form>
  );
}
