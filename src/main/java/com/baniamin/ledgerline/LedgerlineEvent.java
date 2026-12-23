package com.baniamin.ledgerline;

import java.time.Instant;

/**
 * A checked webhook, published as a Spring application event.
 *
 * <p>The same event can arrive twice and events can arrive out of order. Remember the {@code id}, or read the current
 * record with {@link LedgerlineClient}.
 */
public record LedgerlineEvent(String id, String type, Instant createdAt, String objectId, String customerId, String summary) {}
