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
      setUser(await api("/auth/login", {
        method: "POST",
        body: { email, password },
      }));
    }

    async function logout() {
      await api("/auth/logout", { method: "POST" });
      setUser(null);
    }

    async function changePassword(currentPassword, newPassword) {
      const updatedUser = await api("/auth/password", {
        method: "POST",
        body: { currentPassword, newPassword },
      });
      setUser((currentUser) => ({
        ...currentUser,
        ...(updatedUser ?? {}),
        mustChangePassword: false,
      }));
    }

    return { user, loading, login, logout, changePassword };
  }, [user, loading]);

  return <AuthContext value={value}>{children}</AuthContext>;
}
