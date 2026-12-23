package com.baniamin.ledgerline;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param apiKey        a key from the Developers page
 * @param webhookSecret the signing secret from the Webhooks page; webhooks are only received when it is set
 * @param webhookPath   where webhooks arrive
 * @param baseUrl       where Ledgerline runs
 * @param timeout       how long one request may take
 */
@ConfigurationProperties("ledgerline")
public record LedgerlineProperties(
        String apiKey,
        String webhookSecret,
        @DefaultValue("/webhooks/ledgerline") String webhookPath,
        @DefaultValue("https://ledgerline.itsbaniamin.workers.dev") URI baseUrl,
        @DefaultValue("10s") Duration timeout) {

    /** Leaves the secrets out, so they cannot end up in a log. */
    @Override
    public String toString() {
        return "LedgerlineProperties[baseUrl=" + baseUrl + ", webhookPath=" + webhookPath + "]";
    }
}
