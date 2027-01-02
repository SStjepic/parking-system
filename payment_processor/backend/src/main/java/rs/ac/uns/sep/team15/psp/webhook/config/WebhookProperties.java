package rs.ac.uns.sep.team15.psp.webhook.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "psp.webhook")
public record WebhookProperties(
        @DefaultValue("16") int threads,
        @DefaultValue("200") int queueCapacity,
        @DefaultValue("100") int batchSize,
        @DefaultValue("25") int perMerchantBatch,
        @DefaultValue("PT5M") Duration lease,
        @DefaultValue("PT2S") Duration connectTimeout,
        @DefaultValue("PT5S") Duration readTimeout,
        @DefaultValue("PT10S") Duration initialBackoff,
        @DefaultValue("PT1H") Duration maxBackoff,
        @DefaultValue("PT24H") Duration giveUpAfter) {

    public WebhookProperties {
        // A claimed event must stay leased for as long as its merchant's whole batch can take,
        // otherwise another worker could pick it up while it is still being sent.
        Duration worstCase = connectTimeout.plus(readTimeout).multipliedBy(perMerchantBatch);
        if (lease.compareTo(worstCase) <= 0) {
            throw new IllegalStateException("psp.webhook.lease must be longer than " + worstCase);
        }
    }
}