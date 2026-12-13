import { useState } from "react";
import EmployeeAuth from "../components/employee/EmployeeAuth.jsx";
import EmployeeDashboard from "../components/employee/EmployeeDashboard.jsx";

export default function EmployeePortal() {
  const [session, setSession] = useState(null);
  if (!session) {
    return <EmployeeAuth onAuthenticated={setSession} />;
  }
  return <EmployeeDashboard session={session} onLogout={() => setSession(null)} />;
}