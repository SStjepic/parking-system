import { useEffect, useState } from "react";
import { AUTO_REDIRECT_SECONDS, secondsLeft } from "../lib/autoRedirect.js";
import { isSafeRedirect, redirectTo } from "../lib/redirect.js";

export function useAutoRedirect(url, seconds = AUTO_REDIRECT_SECONDS) {
  const enabled = isSafeRedirect(url);
  const [deadline] = useState(() => Date.now() + seconds * 1000);
  const [left, setLeft] = useState(seconds);

  useEffect(() => {
    if (!enabled) {
      return undefined;
    }
    const timer = setInterval(() => {
      const next = secondsLeft(deadline, Date.now());
      setLeft(next);
      if (next === 0) {
        clearInterval(timer);
        redirectTo(url);
      }
    }, 1000);
    return () => clearInterval(timer);
  }, [enabled, url, deadline]);

  return { enabled, left };
}
