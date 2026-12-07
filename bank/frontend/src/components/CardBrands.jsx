import { messages } from "../lib/messages.js";

const BADGES = {
  VISA: (
    <svg viewBox="0 0 48 30" role="img" aria-label="Visa" className="h-8 w-12">
      <rect width="48" height="30" rx="4" fill="#1a1f71" />
      <text
        x="24"
        y="20"
        textAnchor="middle"
        fontSize="13"
        fontWeight="700"
        fontStyle="italic"
        fill="#ffffff"
        fontFamily="Arial, sans-serif"
      >
        VISA
      </text>
    </svg>
  ),
  MASTERCARD: (
    <svg
      viewBox="0 0 48 30"
      role="img"
      aria-label="Mastercard"
      className="h-8 w-12"
    >
      <rect width="48" height="30" rx="4" fill="#ffffff" stroke="#cbd5e1" />
      <circle cx="19" cy="15" r="9" fill="#eb001b" />
      <circle cx="29" cy="15" r="9" fill="#f79e1b" fillOpacity="0.9" />
    </svg>
  ),
  DINACARD: (
    <svg
      viewBox="0 0 48 30"
      role="img"
      aria-label="DinaCard"
      className="h-8 w-12"
    >
      <rect width="48" height="30" rx="4" fill="#0b5394" />
      <text
        x="24"
        y="19"
        textAnchor="middle"
        fontSize="11"
        fontWeight="700"
        fill="#ffffff"
        fontFamily="Arial, sans-serif"
      >
        DINA
      </text>
    </svg>
  ),
};

export default function CardBrands({ accepted, active }) {
  return (
    <ul
      className="flex items-center gap-2"
      aria-label={messages.form.acceptedCards}
    >
      {accepted.map((id) => {
        const highlighted = active === id;
        const dimmed = active !== null && !highlighted;
        return (
          <li
            key={id}
            className={`rounded transition-opacity ${highlighted ? "ring-2 ring-slate-900" : ""} ${
              dimmed ? "opacity-40" : ""
            }`}
          >
            {BADGES[id] ?? <span className="text-xs text-slate-500">{id}</span>}
          </li>
        );
      })}
    </ul>
  );
}
