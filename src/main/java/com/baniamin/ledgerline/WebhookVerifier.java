package com.baniamin.ledgerline;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Tells a real webhook from a made-up, changed or replayed one. */
public class WebhookVerifier {
    private static final Pattern HEADER = Pattern.compile("t=(\\d{1,12}),v1=([0-9a-f]{64})");
    private static final long TOLERANCE_SECONDS = 300;

    private final SecretKeySpec key;
    private final Clock clock;

    public WebhookVerifier(String secret) { this(secret, Clock.systemUTC()); }

    WebhookVerifier(String secret, Clock clock) {
        this.key = new SecretKeySpec(secret.strip().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.clock = clock;
    }

    /**
     * @param signature the Ledgerline-Signature header, or null
     * @param body      the exact bytes that arrived, not JSON written again
     */
    public boolean isValid(String signature, byte[] body) {
        var parts = HEADER.matcher(signature == null ? "" : signature);
        if (!parts.matches()) return false;
        if (Math.abs(clock.instant().getEpochSecond() - Long.parseLong(parts.group(1))) > TOLERANCE_SECONDS) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            mac.update((parts.group(1) + ".").getBytes(StandardCharsets.UTF_8));
            // Takes the same time wherever the first difference is.
            return MessageDigest.isEqual(mac.doFinal(body), HexFormat.of().parseHex(parts.group(2)));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
