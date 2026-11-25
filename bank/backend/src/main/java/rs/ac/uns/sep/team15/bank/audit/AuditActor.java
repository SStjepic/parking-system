package rs.ac.uns.sep.team15.bank.audit;

public final class AuditActor {

    private AuditActor() {
    }

    public static String system() {
        return "system";
    }

    public static String anonymous() {
        return "anonymous";
    }

    public static String merchant(String pspMerchantId) {
        return "merchant:" + pspMerchantId;
    }

    public static String employee(String employeeId) {
        return "employee:" + employeeId;
    }

    public static String customer(String customerId) {
        return "customer:" + customerId;
    }
}