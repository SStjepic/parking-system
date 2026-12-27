import { Link } from "react-router";
import { useAuth } from "../auth/AuthContext.js";
import { AuthForm } from "../components/AuthForm.jsx";

export function RegisterPage() {
  const { register } = useAuth();
  return (
    <AuthForm
      title="Registracija"
      submitLabel="Napravi nalog"
      onSubmit={register}
      passwordHint="Najmanje 8 karaktera."
      footer={
        <>
          Već imate nalog?{" "}
          <Link to="/login" className="underline">
            Prijavite se
          </Link>
        </>
      }
    />
  );
}
