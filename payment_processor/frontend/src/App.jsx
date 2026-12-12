import "./index.css";
import { AuthProvider } from "./auth/AuthProvider.jsx";
import { useAuth } from "./auth/AuthContext.js";
import { ChangePasswordPage } from "./pages/ChangePasswordPage.jsx";
import { HomePage } from "./pages/HomePage.jsx";
import { LoginPage } from "./pages/LoginPage.jsx";
import { MerchantDashboardPage } from "./pages/MerchantDashboardPage.jsx";

function AppContent() {
  const { user, loading, logout, changePassword } = useAuth();
  if (loading) return null;
  if (!user) return <LoginPage />;
  if (user.role === "MERCHANT") {
    if (user.mustChangePassword !== false) {
      return <ChangePasswordPage email={user.email} onLogout={logout} onSubmit={changePassword} />;
    }
    return <MerchantDashboardPage email={user.email} role={user.role} onLogout={logout} />;
  }
  return <HomePage email={user.email} role={user.role} onLogout={logout} />;
}

function App() {
  return (
    <AuthProvider>
      <AppContent />
    </AuthProvider>
  );
}

export default App;
