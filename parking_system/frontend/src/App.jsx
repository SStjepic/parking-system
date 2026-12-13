import { BrowserRouter, Navigate, Route, Routes } from "react-router";
import "./index.css";
import { useAuth } from "./auth/AuthContext.js";
import { AuthProvider } from "./auth/AuthProvider.jsx";
import { Layout } from "./components/Layout.jsx";
import { GuestOnly, RequireAuth } from "./components/RequireAuth.jsx";
import { CheckoutPage } from "./pages/CheckoutPage.jsx";
import { HistoryPage } from "./pages/HistoryPage.jsx";
import { HomePage } from "./pages/HomePage.jsx";
import { LoginPage } from "./pages/LoginPage.jsx";
import { PaymentResultPage } from "./pages/PaymentResultPage.jsx";
import { RegisterPage } from "./pages/RegisterPage.jsx";
import { SessionDetailPage } from "./pages/SessionDetailPage.jsx";
import { VehiclesPage } from "./pages/VehiclesPage.jsx";
import { ZonesPage } from "./pages/ZonesPage.jsx";

function AppRoutes() {
  const { loading } = useAuth();
  if (loading) return null;

  return (
    <Routes>
      <Route element={<GuestOnly />}>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
      </Route>
      <Route element={<RequireAuth />}>
        <Route element={<Layout />}>
          <Route index element={<HomePage />} />
          <Route path="/zones" element={<ZonesPage />} />
          <Route path="/checkout" element={<CheckoutPage />} />
          <Route path="/vehicles" element={<VehiclesPage />} />
          <Route path="/history" element={<HistoryPage />} />
          <Route path="/sessions/:id" element={<SessionDetailPage />} />
          {/* PSP return URLs (contract docs/api/psp-parking.md); the page ignores which one it is. */}
          <Route path="/payment/success" element={<PaymentResultPage />} />
          <Route path="/payment/failed" element={<PaymentResultPage />} />
          <Route path="/payment/error" element={<PaymentResultPage />} />
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <AppRoutes />
      </AuthProvider>
    </BrowserRouter>
  );
}

export default App;
