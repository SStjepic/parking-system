import StatusMessage from "../components/StatusMessage.jsx";
import { messages } from "../lib/messages.js";

export default function NotFoundPage() {
  return (
    <StatusMessage
      title={messages.pageNotFound.title}
      text={messages.pageNotFound.text}
    />
  );
}
