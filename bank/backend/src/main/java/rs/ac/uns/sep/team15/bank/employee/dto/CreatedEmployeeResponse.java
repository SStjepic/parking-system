package rs.ac.uns.sep.team15.bank.employee.dto;

public record CreatedEmployeeResponse(EmployeeAdminView employee, String temporaryPassword) {

    @Override
    public String toString() {
        return "CreatedEmployeeResponse[employee=" + employee + ", temporaryPassword=redacted]";
    }
}