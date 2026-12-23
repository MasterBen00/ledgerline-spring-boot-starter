package com.baniamin.ledgerline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.event.EventListener;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"ledgerline.api-key=sk_test_x", "ledgerline.webhook-secret=whsec_test"})
@AutoConfigureMockMvc
class WebhookTest {
    /** No component scan: like in a real app, only the auto-configuration may find the starter. */
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class App {
        final List<LedgerlineEvent> received = new ArrayList<>();
        boolean broken;

        @EventListener
        void on(LedgerlineEvent event) {
            if (broken) throw new IllegalStateException("The database is down.");
            received.add(event);
        }
    }

    static final String BODY = "{\"id\":\"evt_9\",\"type\":\"payment.failed\",\"createdAt\":\"2027-01-08T09:00:00.000Z\",\"objectId\":\"inv_11\",\"customerId\":\"cus_1\",\"summary\":\"Payment of ৳99.00 failed\",\"later\":1}";
    @Autowired MockMvc mvc;
    @Autowired App app;

    @BeforeEach
    void reset() { app.received.clear(); app.broken = false; }

    @Test
    void passesOnARealOne() throws Exception {
        send(sign("whsec_test", Instant.now(), BODY), BODY, 204);
        assertThat(app.received).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo("payment.failed");
            assertThat(e.createdAt()).isEqualTo("2027-01-08T09:00:00Z");
            assertThat(e.summary()).contains("৳");
        });
    }

    @Test
    void refusesFakeChangedOldAndUnsignedOnes() throws Exception {
        send(sign("whsec_other", Instant.now(), BODY), BODY, 401);
        send(sign("whsec_test", Instant.now(), BODY), BODY.replace("cus_1", "cus_2"), 401);
        send(sign("whsec_test", Instant.now().minusSeconds(400), BODY), BODY, 401);
        send(sign("whsec_test", Instant.now().plusSeconds(400), BODY), BODY, 401);
        send("t=1,v1=zz", BODY, 401);
        mvc.perform(post("/webhooks/ledgerline").content(BODY)).andExpect(status().isUnauthorized());
        assertThat(app.received).isEmpty();
    }

    @Test
    void asksForItAgainWhenTheAppFails() {
        app.broken = true;
        // MockMvc hands the exception over; a real server answers 500.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> send(sign("whsec_test", Instant.now(), BODY), BODY, 500)).hasRootCauseMessage("The database is down.");
    }

    /** This signature was made by the code that sends webhooks. */
    @Test
    void agreesWithTheSender() {
        var verifier = new WebhookVerifier("whsec_shared", Clock.fixed(Instant.ofEpochSecond(1_800_000_000), ZoneOffset.UTC));
        assertThat(verifier.isValid("t=1800000000,v1=00f6cf576341161a4ee681fd6d92d06f4a9a602693463791a91f9a80f39dcdc7", "{\"id\":\"evt_1\",\"summary\":\"৳99\"}".getBytes(StandardCharsets.UTF_8))).isTrue();
    }

    private void send(String signature, String body, int expected) throws Exception {
        mvc.perform(post("/webhooks/ledgerline").contentType("application/json").header("Ledgerline-Signature", signature).content(body)).andExpect(status().is(expected));
    }

    private static String sign(String secret, Instant at, String body) throws Exception {
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "t=" + at.getEpochSecond() + ",v1=" + HexFormat.of().formatHex(mac.doFinal((at.getEpochSecond() + "." + body).getBytes(StandardCharsets.UTF_8)));
    }
}
