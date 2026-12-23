package com.baniamin.ledgerline;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives webhooks and passes the checked ones on as {@link LedgerlineEvent}. When a listener fails the answer is an
 * error, and Ledgerline sends the event again later.
 */
@RestController
class WebhookController {
    private static final int MAX_BYTES = 64 * 1024;

    private final WebhookVerifier verifier;
    private final JsonMapper json;
    private final ApplicationEventPublisher events;

    WebhookController(WebhookVerifier verifier, JsonMapper json, ApplicationEventPublisher events) {
        this.verifier = verifier;
        this.json = json;
        this.events = events;
    }

    @PostMapping("${ledgerline.webhook-path:/webhooks/ledgerline}")
    ResponseEntity<Void> receive(HttpServletRequest request) throws IOException {
        // Read by hand, because the signature covers the exact bytes and anyone can send here.
        byte[] body = request.getInputStream().readNBytes(MAX_BYTES + 1);
        if (body.length > MAX_BYTES || !verifier.isValid(request.getHeader("Ledgerline-Signature"), body)) return ResponseEntity.status(401).build();
        events.publishEvent(json.readValue(body, LedgerlineEvent.class));
        return ResponseEntity.noContent().build();
    }
}
