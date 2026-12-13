import { formatRemaining } from "../lib/countdown.js";
import { messages } from "../lib/messages.js";

export default function Countdown({ remaining }) {
  const urgent = remaining <= 60;
  return (
    <p
      role="timer"
      aria-live="off"
      className={`text-sm ${urgent ? "font-semibold text-red-700" : "text-slate-600"}`}
    >
      {messages.form.timeLeft}:{" "}
      <span className="tabular-nums">{formatRemaining(remaining)}</span>
    </p>
  );
}
