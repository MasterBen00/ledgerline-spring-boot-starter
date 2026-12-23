package com.baniamin.ledgerline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.baniamin.ledgerline.Ledgerline.*;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The answers in api-examples.json were made by the real service. They are also the examples in its API documentation. */
class LedgerlineClientTest {
    record Seen(String method, String uri, String body, String key) {}

    private final JsonMapper json = LedgerlineAutoConfiguration.mapper();
    private final JsonNode examples = json.readTree(getClass().getResourceAsStream("/api-examples.json"));
    private final List<Seen> seen = new ArrayList<>();
    private int failures;
    private int failWith;
    private String failBody = "";
    private HttpServer server;
    private LedgerlineClient client;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1", exchange -> {
            var path = exchange.getRequestURI().getPath().substring(3);
            seen.add(new Seen(exchange.getRequestMethod(), exchange.getRequestURI().toString(), new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), exchange.getRequestHeaders().getFirst("Idempotency-Key")));
            if (failures > 0) {
                failures--;
                // Zero drops the connection without an answer.
                if (failWith > 0) { exchange.sendResponseHeaders(failWith, 0); exchange.getResponseBody().write(failBody.getBytes(StandardCharsets.UTF_8)); }
                exchange.close();
                return;
            }
            var example = examples.get(exchange.getRequestMethod() + " " + path.replaceFirst("/[a-z]+_\\d+", "/:id"));
            var body = json.writeValueAsBytes(example);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        client = new LedgerlineClient(RestClient.create(), URI.create("http://127.0.0.1:" + server.getAddress().getPort()), json, null, 1);
    }

    @AfterEach
    void stop() { server.stop(0); }

    @Test
    void understandsEveryAnswerItReads() {
        assertThat(client.createCustomer("Blue Kite", "pay@bluekite.example", "USD")).satisfies(c -> {
            assertThat(c.id()).isEqualTo("cus_6");
            assertThat(c.createdAt()).isBetween(Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2028-01-01T00:00:00Z"));
        });
        assertThat(client.customer("cus_6").currency()).isEqualTo("USD");
        assertThat(client.setCard("cus_6", "ok").card()).isEqualTo("ok");
        assertThat(client.prices()).isNotEmpty().allSatisfy(p -> assertThat(p.interval()).isNotBlank());
        assertThat(client.createSubscription(new NewSubscription("cus_6", "price_7", 3, 0, "SPRING25"))).satisfies(s -> {
            assertThat(s.price().kind()).isEqualTo("seat");
            assertThat(s.coupon().percentOff()).isEqualTo(25);
            assertThat(s.grantsAccess()).isTrue();
            assertThat(s.periodEnd()).isAfter(s.periodStart());
        });
        assertThat(client.subscription("sub_7").quantity()).isEqualTo(3);
        assertThat(client.subscriptions("cus_6")).isNotEmpty();
        assertThat(client.previewChange("sub_7", "price_7", 5).amountDue()).isPositive();
        assertThat(client.change("sub_7", "price_7", 5).quantity()).isEqualTo(5);
        assertThat(client.cancelAtPeriodEnd("sub_7").cancelAtPeriodEnd()).isTrue();
        assertThat(client.resume("sub_7").cancelAtPeriodEnd()).isFalse();
        assertThat(client.reportUsage(List.of(new UsageReport("a", "sub_4", 1250)))).isEqualTo(new UsageResult(1, 0));
        assertThat(client.invoices("cus_6", null).data()).isNotEmpty();
        assertThat(client.invoice("inv_11").lines()).isNotEmpty();
        assertThat(client.pay("inv_11").payments()).isNotEmpty();
        assertThat(client.openPortal("cus_6", "https://bluekite.example/account").url()).contains("/portal#");
    }

    @Test
    void sendsWhatTheApiExpects() {
        client.createSubscription(new NewSubscription("cus_6", "price_7"));
        client.invoices("cus_1&status=void", "inv_9");
        // Unset values are left out: the API refuses null.
        assertThat(json.readTree(seen.get(0).body())).isEqualTo(json.readTree("{\"customerId\":\"cus_6\",\"priceId\":\"price_7\"}"));
        assertThat(seen.get(1).uri()).isEqualTo("/v1/invoices?customerId=cus_1%26status%3Dvoid&before=inv_9");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 503})
    void repeatsTheSameRequestWithTheSameKey(int status) {
        failures = 2;
        failWith = status;
        assertThat(client.pay("inv_11")).isNotNull();
        assertThat(seen).hasSize(3);
        assertThat(seen.stream().map(Seen::key).distinct()).hasSize(1).doesNotContainNull();
        client.pay("inv_11");
        assertThat(seen.get(3).key()).isNotEqualTo(seen.get(0).key());
        client.withIdempotencyKey("signup-1").pay("inv_11");
        assertThat(seen.get(4).key()).isEqualTo("signup-1");
    }

    @Test
    void explainsRefusalsAndDoesNotRepeatThem() {
        failures = 1;
        failWith = 409;
        failBody = "{\"error\":{\"code\":\"already_paid\",\"message\":\"This invoice is already paid.\"}}";
        assertThatThrownBy(() -> client.pay("inv_1")).isInstanceOfSatisfying(LedgerlineException.class, e -> {
            assertThat(e.status()).isEqualTo(409);
            assertThat(e.code()).isEqualTo("already_paid");
        }).hasMessage("This invoice is already paid.");
        assertThat(seen).hasSize(1);
    }

    @Test
    void givesUpAfterThreeTries() {
        failures = 9;
        // A POST, because Java itself repeats a GET once when the connection drops.
        assertThatThrownBy(() -> client.pay("inv_11")).isInstanceOfSatisfying(LedgerlineException.class, e -> assertThat(e.code()).isEqualTo("no_answer"));
        assertThat(seen).hasSize(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"../customers", "cus_1/card", "", "cus_1?x=1"})
    void refusesIdsThatWouldChangeTheAddress(String id) {
        assertThatThrownBy(() -> client.customer(id)).isInstanceOf(IllegalArgumentException.class);
        assertThat(seen).isEmpty();
    }

    @Test
    void neverSendsTheKeyUnprotected() {
        var plain = new LedgerlineProperties("sk_test_x", null, "/w", URI.create("http://billing.example"), Duration.ofSeconds(1));
        assertThatThrownBy(() -> new LedgerlineClient(plain, json)).hasMessageContaining("https");
        assertThat(plain.toString()).doesNotContain("sk_test_x");
    }
}
