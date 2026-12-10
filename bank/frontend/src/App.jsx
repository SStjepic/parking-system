import "./index.css";
import Layout from "./components/Layout.jsx";
import EmployeePortal from "./pages/EmployeePortal.jsx";
import CustomerPortal from "./pages/CustomerPortal.jsx";
import NotFoundPage from "./pages/NotFoundPage.jsx";
import PaymentPage from "./pages/PaymentPage.jsx";
import { isCustomerPortalPath, isEmployeePortalPath, parsePaymentId } from "./lib/route.js";

function App({ pathname }) {
  const paymentId = parsePaymentId(pathname);
  const employeePortal = isEmployeePortalPath(pathname);
  const customerPortal = isCustomerPortalPath(pathname);
  return (
    <Layout employee={employeePortal} customer={customerPortal}>
      {employeePortal ? <EmployeePortal /> : customerPortal ? <CustomerPortal /> : paymentId ? <PaymentPage paymentId={paymentId} /> : <NotFoundPage />}
    </Layout>
  );
}

export default App;
