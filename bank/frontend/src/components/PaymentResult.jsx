import { isSafeRedirect, redirectTo } from "../lib/redirect.js";
import { messages, resultMessage } from "../lib/messages.js";
import StatusMessage from "./StatusMessage.jsx";

export default function PaymentResult({ result }) {
  const message = resultMessage(result);
  const tone = result.outcome === "SUCCESS" ? "success" : "error";
  const canContinue = isSafeRedirect(result.redirectUrl);

  return (
    <StatusMessage
      title={message.title}
      text={message.text}
      tone={tone}
      live="alert"
    >
      {canContinue ? (
        <button
          type="button"
          onClick={() => redirectTo(result.redirectUrl)}
          className="mt-4 w-full rounded-md bg-slate-900 px-4 py-2.5 text-sm font-semibold text-white hover:bg-slate-700 focus:outline-none focus:ring-2 focus:ring-slate-900 focus:ring-offset-2"
        >
          {messages.result.continue}
        </button>
      ) : null}
    </StatusMessage>
  );
}
