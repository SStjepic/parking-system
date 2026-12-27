import { Link } from "react-router";
import { useAuth } from "../auth/AuthContext.js";
import { AuthForm } from "../components/AuthForm.jsx";

export function LoginPage() {
  const { login } = useAuth();
  return (
    <AuthForm
      title="Prijava"
      submitLabel="Prijavi se"
      onSubmit={login}
      footer={
        <>
          Nemate nalog?{" "}
          <Link to="/register" className="underline">
            Registrujte se
          </Link>
        </>
      }
    />
  );
}
