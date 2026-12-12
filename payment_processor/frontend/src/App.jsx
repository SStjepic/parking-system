import "./index.css";
import { AuthProvider } from "./auth/AuthProvider.jsx";
import { useAuth } from "./auth/AuthContext.js";
import { HomePage } from "./pages/HomePage.jsx";
import { LoginPage } from "./pages/LoginPage.jsx";

function AppContent() {
  const { user, loading, logout } = useAuth();
  if (loading) return null;
  return (
    user ? <HomePage email={user.email} onLogout={logout} /> : <LoginPage />
  );
}

function App() {
  return (
    <AuthProvider>
      <AppContent />
    </AuthProvider>
  );
}

export default App;
