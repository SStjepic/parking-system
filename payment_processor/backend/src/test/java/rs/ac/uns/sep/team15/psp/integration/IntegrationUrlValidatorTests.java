package rs.ac.uns.sep.team15.psp.integration;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.psp.integration.dto.UpdateUrlsRequest;
import rs.ac.uns.sep.team15.psp.integration.dto.UrlsResponse;
import rs.ac.uns.sep.team15.psp.integration.exception.InvalidIntegrationUrlException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IntegrationUrlValidatorTests {

    private final IntegrationUrlValidator validator = new IntegrationUrlValidator();

    @Test
    void acceptsHttpsUrlsAndTrimsWhitespace() {
        UrlsResponse urls = validator.validate(new UpdateUrlsRequest(
                "  https://merchant.example/success  ",
                "https://merchant.example/failed",
                "https://merchant.example/error",
                "https://merchant.example/webhook"));

        assertThat(urls.successUrl()).isEqualTo("https://merchant.example/success");
        assertThat(urls.failedUrl()).isEqualTo("https://merchant.example/failed");
        assertThat(urls.errorUrl()).isEqualTo("https://merchant.example/error");
        assertThat(urls.webhookUrl()).isEqualTo("https://merchant.example/webhook");
    }

    @Test
    void rejectsInsecureUrlsCredentialsFragmentsAndMissingHosts() {
        UpdateUrlsRequest request = new UpdateUrlsRequest(
                "http://merchant.example/success",
                "https://user:password@merchant.example/failed",
                "https://merchant.example/error#result",
                "https:///webhook");

        assertThatThrownBy(() -> validator.validate(request))
                .isInstanceOfSatisfying(InvalidIntegrationUrlException.class, exception ->
                        assertThat(exception.getFieldErrors()).containsKeys(
                                "successUrl", "failedUrl", "errorUrl", "webhookUrl"));
    }
}