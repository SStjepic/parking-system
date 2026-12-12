import { useAuth } from "../auth/AuthContext.js";
import { AuthForm } from "../components/AuthForm.jsx";

export function LoginPage() {
  const { login } = useAuth();
  return <AuthForm title="Payment Service Provider" submitLabel="Log in" onSubmit={login} />;
}
