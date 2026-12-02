/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.config;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;

/** Manager-process-private fingerprints prevent exposed revisions from becoming password guessing oracles. */
public final class SendingIdentityRevision {
    private static final byte[] KEY = new byte[32];
    static { new SecureRandom().nextBytes(KEY); }
    private SendingIdentityRevision() { }

    /** Attests the actual immutable configuration and credential loaded by a manager-owned runtime. */
    public static String runtime(MailConfiguration configuration, String secret) {
        return opaque(configuration.toString() + "\u0000" + secret);
    }

    /** Returns an opaque process-scoped revision; raw inputs and secret references never leave this product. */
    static String opaque(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(KEY, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException impossible) { throw new IllegalStateException("Fingerprint unavailable", impossible); }
    }
}
