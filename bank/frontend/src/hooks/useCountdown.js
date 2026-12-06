import { useEffect, useState } from "react";
import { remainingSeconds } from "../lib/countdown.js";

export function useCountdown(expiresAt) {
  const [remaining, setRemaining] = useState(() => remainingSeconds(expiresAt));

  useEffect(() => {
    const timer = setInterval(() => {
      const next = remainingSeconds(expiresAt);
      setRemaining(next);
      if (next === 0) {
        clearInterval(timer);
      }
    }, 1000);
    return () => clearInterval(timer);
  }, [expiresAt]);

  return remaining;
}
