package com.baniamin.ledgerline;

import com.baniamin.ledgerline.Ledgerline.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls the Ledgerline API. Safe to share between threads.
 *
 * <p>A request that gets no answer, or a server error, is tried twice more. Every POST carries an Idempotency-Key, so
 * trying again never does something twice.
 */
public class LedgerlineClient {
    private static final int TRIES = 3;

    private final RestClient http;
    private final URI baseUrl;
    private final JsonMapper json;
    private final String idempotencyKey;
    private final long firstWait;

    public LedgerlineClient(LedgerlineProperties properties, JsonMapper json) {
        this(client(properties), properties.baseUrl(), json, null, 500);
    }

    LedgerlineClient(RestClient http, URI baseUrl, JsonMapper json, String idempotencyKey, long firstWait) {
        this.http = http;
        this.baseUrl = baseUrl;
        this.json = json;
        this.idempotencyKey = idempotencyKey;
        this.firstWait = firstWait;
    }

    private static RestClient client(LedgerlineProperties properties) {
        String key = properties.apiKey();
        if (key == null || key.isBlank()) throw new IllegalStateException("Set ledgerline.api-key to a key from the Developers page of Ledgerline.");
        URI url = properties.baseUrl();
        boolean local = List.of("localhost", "127.0.0.1", "[::1]").contains(String.valueOf(url.getHost()));
        // Anything else would send the key unprotected.
        if (!"https".equals(url.getScheme()) && !local) throw new IllegalStateException("ledgerline.base-url must start with https.");
        // Without https Java asks to switch to HTTP/2, and some development servers hang up on that.
        var version = "https".equals(url.getScheme()) ? HttpClient.Version.HTTP_2 : HttpClient.Version.HTTP_1_1;
        var requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder().version(version).connectTimeout(properties.timeout()).build());
        requests.setReadTimeout(properties.timeout());
        return RestClient.builder().requestFactory(requests).defaultHeader("Authorization", "Bearer " + key.strip()).build();
    }

    /**
     * The same client using your own key for its next POST. Use it when a request must happen once even if your app
     * restarts in between, for example {@code withIdempotencyKey("signup-" + userId)}. Use each key for one request only.
     */
    public LedgerlineClient withIdempotencyKey(String key) { return new LedgerlineClient(http, baseUrl, json, key, firstWait); }

    public Customer createCustomer(String name, String email, String currency) {
        return post("/customers", Map.of("name", name, "email", email, "currency", currency), Customer.class);
    }
    public Customer customer(String id) { return get("/customers/" + id(id), Map.of(), Customer.class); }
    /** @param card a test behaviour: ok, declined or insufficient_funds */
    public Customer setCard(String customerId, String card) { return post("/customers/" + id(customerId) + "/card", Map.of("card", card), Customer.class); }

    public List<Price> prices() { return get("/prices", Map.of(), new TypeReference<Page<Price>>() {}).data(); }

    public Subscription createSubscription(NewSubscription subscription) { return post("/subscriptions", subscription, Subscription.class); }
    public Subscription subscription(String id) { return get("/subscriptions/" + id(id), Map.of(), Subscription.class); }
    public List<Subscription> subscriptions(String customerId) {
        return get("/subscriptions", Map.of("customerId", customerId), new TypeReference<Page<Subscription>>() {}).data();
    }
    /** What a change would cost now, without making it. */
    public ChangePreview previewChange(String subscriptionId, String priceId, int quantity) {
        return post("/subscriptions/" + id(subscriptionId) + "/preview", Map.of("priceId", priceId, "quantity", quantity), ChangePreview.class);
    }
    public Subscription change(String subscriptionId, String priceId, int quantity) {
        return post("/subscriptions/" + id(subscriptionId) + "/change", Map.of("priceId", priceId, "quantity", quantity), Subscription.class);
    }
    public Subscription cancelAtPeriodEnd(String subscriptionId) { return cancel(subscriptionId, "period_end"); }
    public Subscription cancelNow(String subscriptionId) { return cancel(subscriptionId, "now"); }
    private Subscription cancel(String id, String when) { return post("/subscriptions/" + id(id) + "/cancel", Map.of("when", when), Subscription.class); }
    public Subscription resume(String subscriptionId) { return post("/subscriptions/" + id(subscriptionId) + "/resume", Map.of(), Subscription.class); }

    public UsageResult reportUsage(List<UsageReport> reports) { return post("/usage", Map.of("data", reports), UsageResult.class); }

    /** Newest first. @param before the last id of the previous page, or null for the first one */
    public Page<Invoice> invoices(String customerId, String before) {
        var query = new LinkedHashMap<String, String>();
        query.put("customerId", customerId);
        if (before != null) query.put("before", before);
        return get("/invoices", query, new TypeReference<>() {});
    }
    public Invoice invoice(String id) { return get("/invoices/" + id(id), Map.of(), Invoice.class); }
    /** Look at the status of the result: a declined card is not an exception. */
    public Invoice pay(String invoiceId) { return post("/invoices/" + id(invoiceId) + "/pay", Map.of(), Invoice.class); }

    /** A page where the customer manages their own plan. Send them to its url; it works for an hour. */
    public PortalSession openPortal(String customerId, String returnUrl) {
        return post("/portal-sessions", Map.of("customerId", customerId, "returnUrl", returnUrl), PortalSession.class);
    }

    /** For addresses without a method here. {@code path} starts after /v1. */
    public <T> T get(String path, Map<String, String> query, Class<T> type) { return read(send(HttpMethod.GET, path, query, null), json.constructType(type)); }
    public <T> T post(String path, Object body, Class<T> type) { return read(send(HttpMethod.POST, path, Map.of(), body), json.constructType(type)); }
    private <T> T get(String path, Map<String, String> query, TypeReference<T> type) { return read(send(HttpMethod.GET, path, query, null), json.constructType(type.getType())); }

    private record Answer(int status, byte[] body) {}

    private byte[] send(HttpMethod method, String path, Map<String, String> query, Object body) {
        var builder = UriComponentsBuilder.fromUri(baseUrl).path("/v1" + path);
        query.keySet().forEach(name -> builder.queryParam(name, "{" + name + "}"));
        URI uri = builder.encode().buildAndExpand(query).toUri();
        byte[] content = body == null ? null : json.writeValueAsBytes(body);
        String key = idempotencyKey == null ? UUID.randomUUID().toString() : idempotencyKey;
        for (int attempt = 1; ; attempt++) {
            Answer answer = null;
            ResourceAccessException lost = null;
            try {
                var request = http.method(method).uri(uri).accept(MediaType.APPLICATION_JSON);
                if (content != null) request.contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", key).body(content);
                answer = request.exchange((sent, response) -> new Answer(response.getStatusCode().value(), response.getBody().readAllBytes()));
            } catch (ResourceAccessException error) {
                lost = error;
            }
            if (answer != null && answer.status() < 300) return answer.body();
            if (attempt < TRIES && (answer == null || answer.status() >= 500)) { pause(firstWait * attempt); continue; }
            if (answer == null) throw new LedgerlineException(0, "no_answer", "Ledgerline could not be reached.", lost);
            throw refusal(answer);
        }
    }

    private LedgerlineException refusal(Answer answer) {
        String code = "unknown";
        String message = "Ledgerline answered with status " + answer.status() + ".";
        try {
            JsonNode error = json.readTree(answer.body()).path("error");
            code = error.path("code").asString(code);
            message = error.path("message").asString(message);
        } catch (JacksonException notJson) { /* the status says enough */ }
        return new LedgerlineException(answer.status(), code, message, null);
    }

    private <T> T read(byte[] body, tools.jackson.databind.JavaType type) {
        try {
            return json.readValue(body, type);
        } catch (JacksonException error) {
            throw new LedgerlineException(200, "unreadable", "The answer from Ledgerline could not be read.", error);
        }
    }

    /** An id becomes part of an address, so nothing else may pass. */
    private static String id(String id) {
        if (id == null || !id.matches("[a-z]+_\\d+")) throw new IllegalArgumentException("Not a Ledgerline id: " + id);
        return id;
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new LedgerlineException(0, "interrupted", "Stopped while waiting to try again.", stopped);
        }
    }
}
