import "./index.css";
import Layout from "./components/Layout.jsx";
import EmployeePortal from "./pages/EmployeePortal.jsx";
import NotFoundPage from "./pages/NotFoundPage.jsx";
import PaymentPage from "./pages/PaymentPage.jsx";
import { isEmployeePortalPath, parsePaymentId } from "./lib/route.js";

function App({ pathname }) {
  const paymentId = parsePaymentId(pathname);
  const employeePortal = isEmployeePortalPath(pathname);
  return (
    <Layout employee={employeePortal}>
      {employeePortal ? <EmployeePortal /> : paymentId ? <PaymentPage paymentId={paymentId} /> : <NotFoundPage />}
    </Layout>
  );
}

export default App;
