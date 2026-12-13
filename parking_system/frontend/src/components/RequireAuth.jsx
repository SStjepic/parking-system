import { Navigate, Outlet, useLocation } from "react-router";
import { useAuth } from "../auth/AuthContext.js";

// Remembers the page, so a user whose session timed out on the PSP's page gets back to the return page.
export function RequireAuth() {
  const { user } = useAuth();
  const location = useLocation();
  if (user) return <Outlet />;
  return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
}

export function GuestOnly() {
  const { user } = useAuth();
  const from = useLocation().state?.from;
  // Only an in-app path: "//host" would leave the app.
  const target = typeof from === "string" && from.startsWith("/") && !from.startsWith("//") ? from : "/";
  return user ? <Navigate to={target} replace /> : <Outlet />;
}
