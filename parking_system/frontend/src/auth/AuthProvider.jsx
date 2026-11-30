import { useEffect, useMemo, useState } from "react";
import { api, ApiError, setUnauthorizedHandler } from "../api/client.js";
import { AuthContext } from "./AuthContext.js";

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setUnauthorizedHandler(() => setUser(null));
    api("/auth/me")
      .then(setUser)
      .catch((error) => {
        if (!(error instanceof ApiError && error.status === 401)) console.error(error);
      })
      .finally(() => setLoading(false));
  }, []);

  const value = useMemo(() => {
    async function login(email, password) {
      setUser(await api("/auth/login", { method: "POST", body: { email, password } }));
    }
    return {
      user,
      loading,
      login,
      async register(email, password) {
        await api("/auth/register", { method: "POST", body: { email, password } });
        await login(email, password);
      },
      async logout() {
        await api("/auth/logout", { method: "POST" });
        setUser(null);
      },
    };
  }, [user, loading]);

  return <AuthContext value={value}>{children}</AuthContext>;
}
