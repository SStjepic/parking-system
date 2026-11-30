import { Link } from "react-router";
import { useAuth } from "../auth/AuthContext.js";
import { AuthForm } from "../components/AuthForm.jsx";

export function LoginPage() {
  const { login } = useAuth();
  return (
    <AuthForm
      title="Log in"
      submitLabel="Log in"
      onSubmit={login}
      footer={
        <>
          No account?{" "}
          <Link to="/register" className="underline">
            Register
          </Link>
        </>
      }
    />
  );
}
