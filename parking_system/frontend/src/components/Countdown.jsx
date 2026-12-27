import { useEffect, useState } from "react";
import { formatCountdown } from "../format.js";

// Time left from the browser clock. The server stays the source of truth: onEnd lets the page refetch.
export function Countdown({ endTime, onEnd }) {
  const end = Date.parse(endTime);
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    if (Date.now() >= end) return undefined;
    const timer = setInterval(() => {
      const current = Date.now();
      setNow(current);
      if (current >= end) {
        clearInterval(timer);
        onEnd?.();
      }
    }, 1000);
    return () => clearInterval(timer);
  }, [end, onEnd]);

  const left = end - now;
  return <span className="font-mono tabular-nums">{left > 0 ? formatCountdown(left) : "Isteklo"}</span>;
}
