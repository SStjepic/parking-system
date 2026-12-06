import { useAutoRedirect } from "../hooks/useAutoRedirect.js";
import { messages, redirectNotice, resultMessage } from "../lib/messages.js";
import { redirectTo } from "../lib/redirect.js";
import StatusMessage from "./StatusMessage.jsx";

export default function PaymentResult({ result }) {
  const message = resultMessage(result);
  const tone = result.outcome === "SUCCESS" ? "success" : "error";
  const { enabled, left } = useAutoRedirect(result.redirectUrl);

  return (
    <StatusMessage
      title={message.title}
      text={message.text}
      tone={tone}
      live="alert"
      autoFocus
    >
      {enabled ? (
        <>
          <p aria-live="off" className="mt-3 text-sm text-slate-600">
            {redirectNotice(left)}
          </p>
          <button
            type="button"
            onClick={() => redirectTo(result.redirectUrl)}
            className="mt-3 w-full rounded-md bg-slate-900 px-4 py-2.5 text-sm font-semibold text-white hover:bg-slate-700 focus:outline-none focus:ring-2 focus:ring-slate-900 focus:ring-offset-2"
          >
            {messages.result.continueNow}
          </button>
        </>
      ) : null}
    </StatusMessage>
  );
}
