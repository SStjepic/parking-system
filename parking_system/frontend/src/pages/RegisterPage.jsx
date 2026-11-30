import { Link } from "react-router";
import { useAuth } from "../auth/AuthContext.js";
import { AuthForm } from "../components/AuthForm.jsx";

export function RegisterPage() {
  const { register } = useAuth();
  return (
    <AuthForm
      title="Register"
      submitLabel="Create account"
      onSubmit={register}
      passwordHint="At least 8 characters."
      footer={
        <>
          Already registered?{" "}
          <Link to="/login" className="underline">
            Log in
          </Link>
        </>
      }
    />
  );
}
