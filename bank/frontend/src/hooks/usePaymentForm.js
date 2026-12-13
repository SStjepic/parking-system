import { useEffect, useState } from "react";
import { fetchPaymentForm } from "../api/bankApi.js";

export function usePaymentForm(paymentId) {
  const [state, setState] = useState({ status: "loading" });

  useEffect(() => {
    const controller = new AbortController();
    fetchPaymentForm(paymentId, { signal: controller.signal })
      .then((form) => setState({ status: "ready", form }))
      .catch((error) => {
        if (controller.signal.aborted) {
          return;
        }
        setState({ status: "error", kind: error?.kind ?? "server" });
      });
    return () => controller.abort();
  }, [paymentId]);

  return state;
}
