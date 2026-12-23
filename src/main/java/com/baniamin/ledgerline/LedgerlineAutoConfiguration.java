package com.baniamin.ledgerline;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

@AutoConfiguration
@EnableConfigurationProperties(LedgerlineProperties.class)
public class LedgerlineAutoConfiguration {
    /** Kept apart from the app's own mapper, whose settings are none of our business. Times arrive in milliseconds. */
    static JsonMapper mapper() {
        return JsonMapper.builder().disable(DateTimeFeature.READ_DATE_TIMESTAMPS_AS_NANOSECONDS)
                // Short lists come without hasMore.
                .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .changeDefaultPropertyInclusion(v -> v.withValueInclusion(JsonInclude.Include.NON_NULL)).build();
    }

    @Bean
    @ConditionalOnMissingBean
    LedgerlineClient ledgerlineClient(LedgerlineProperties properties) { return new LedgerlineClient(properties, mapper()); }

    /** An empty value counts as not set, so an app can start before it has a secret. */
    static class HasWebhookSecret implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return StringUtils.hasText(context.getEnvironment().getProperty("ledgerline.webhook-secret"));
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {"org.springframework.web.servlet.DispatcherServlet", "jakarta.servlet.http.HttpServletRequest"})
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @Conditional(HasWebhookSecret.class)
    static class Webhooks {
        @Bean
        @ConditionalOnMissingBean
        WebhookVerifier ledgerlineWebhookVerifier(LedgerlineProperties properties) { return new WebhookVerifier(properties.webhookSecret()); }

        @Bean
        WebhookController ledgerlineWebhookController(WebhookVerifier verifier, ApplicationEventPublisher events) { return new WebhookController(verifier, mapper(), events); }
    }
}
