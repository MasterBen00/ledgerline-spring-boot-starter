package com.baniamin.ledgerline;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

class LedgerlineAutoConfigurationTest {
    private final WebApplicationContextRunner web = new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(LedgerlineAutoConfiguration.class));

    @Test
    void receivesWebhooksOnlyWithASecret() {
        web.withPropertyValues("ledgerline.api-key=sk_test_x", "ledgerline.webhook-secret=").run(app -> assertThat(app).hasSingleBean(LedgerlineClient.class).doesNotHaveBean(WebhookController.class));
        web.withPropertyValues("ledgerline.api-key=sk_test_x", "ledgerline.webhook-secret=whsec_x").run(app -> assertThat(app).hasSingleBean(WebhookController.class));
    }

    @Test
    void worksWithoutAWebServer() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(LedgerlineAutoConfiguration.class))
                .withPropertyValues("ledgerline.api-key=sk_test_x", "ledgerline.webhook-secret=whsec_x")
                .run(app -> assertThat(app).hasSingleBean(LedgerlineClient.class).doesNotHaveBean(WebhookController.class));
    }

    @Test
    void saysWhatIsMissing() {
        web.run(app -> assertThat(app).getFailure().rootCause().hasMessageContaining("ledgerline.api-key"));
    }
}
