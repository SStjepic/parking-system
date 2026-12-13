import { useCallback, useEffect, useRef, useState } from "react";
import { submitCardPayment } from "../api/bankApi.js";
import { IDLE, stateForError } from "../lib/paymentState.js";

export function useCardPayment(paymentId) {
  const [state, setState] = useState(IDLE);
  const busy = useRef(false);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  const submit = useCallback(
    async (card) => {
      if (busy.current) {
        return;
      }
      busy.current = true;
      setState({ status: "submitting", fieldErrors: {}, notice: null });
      try {
        const result = await submitCardPayment(paymentId, card);
        if (mounted.current) {
          setState({ status: "done", result });
        }
      } catch (error) {
        if (mounted.current) {
          setState(stateForError(error));
        }
      } finally {
        busy.current = false;
      }
    },
    [paymentId],
  );

  return { ...state, submit };
}
