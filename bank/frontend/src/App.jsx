import "./index.css";
import Layout from "./components/Layout.jsx";
import { parsePaymentId } from "./lib/route.js";
import NotFoundPage from "./pages/NotFoundPage.jsx";
import PaymentPage from "./pages/PaymentPage.jsx";

function App({ pathname }) {
  const paymentId = parsePaymentId(pathname);
  return (
    <Layout>
      {paymentId ? <PaymentPage paymentId={paymentId} /> : <NotFoundPage />}
    </Layout>
  );
}

export default App;
