package rs.ac.uns.sep.team15.psp.integration.dto;


// Without bean validation annotations: all checks are done in IntegrationUrlValidator,
// so all errors have the same format (per field).
public record UpdateUrlsRequest(String successUrl, String failedUrl, String errorUrl, String webhookUrl) {}