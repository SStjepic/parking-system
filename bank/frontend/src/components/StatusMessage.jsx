import { useEffect, useRef } from "react";

const TONES = {
  neutral: "border-slate-200 bg-white",
  error: "border-red-200 bg-red-50",
  success: "border-green-200 bg-green-50",
};

export default function StatusMessage({
  title,
  text,
  tone = "neutral",
  live = "status",
  autoFocus = false,
  children,
}) {
  const ref = useRef(null);

  useEffect(() => {
    if (autoFocus) {
      ref.current?.focus();
    }
  }, [autoFocus]);

  return (
    <section
      ref={ref}
      tabIndex={-1}
      role={live === "alert" ? "alert" : "status"}
      className={`rounded-lg border p-5 shadow-sm focus:outline-none ${TONES[tone] ?? TONES.neutral}`}
    >
      <h1 className="text-lg font-semibold">{title}</h1>
      {text ? <p className="mt-2 text-sm text-slate-600">{text}</p> : null}
      {children}
    </section>
  );
}
