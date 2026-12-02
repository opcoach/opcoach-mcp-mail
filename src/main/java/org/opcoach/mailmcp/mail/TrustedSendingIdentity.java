/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Website: https://www.opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.mail;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.opcoach.mailmcp.config.SendingIdentityAddress;

/** Caller personalization never grants authority to use a different profile sender or reply channel. */
public record TrustedSendingIdentity(String address, String displayName, String replyTo, String language) {
    public TrustedSendingIdentity {
        address = SendingIdentityAddress.normalize(address);
        displayName = Normalizer.normalize(line(displayName, 400), Normalizer.Form.NFC);
        if (displayName.codePointCount(0, displayName.length()) > 200) throw new IllegalArgumentException("Invalid sender display name.");
        replyTo = replyTo == null || replyTo.isBlank() ? address : SendingIdentityAddress.normalize(replyTo);
        if (!replyTo.equals(address)) throw new IllegalArgumentException("Unverified reply address.");
        language = line(language, 64);
        try { language = new Locale.Builder().setLanguageTag(language).build().toLanguageTag(); }
        catch (RuntimeException invalid) { throw new IllegalArgumentException("Invalid communication language."); }
        if (language.equals("und")) throw new IllegalArgumentException("Invalid communication language.");
    }
    public static TrustedSendingIdentity parse(Object raw) {
        if (raw == null) return null;
        if (!(raw instanceof Map<?, ?> values) || !Set.of("address", "displayName", "replyTo", "language").containsAll(values.keySet())
                || !values.keySet().containsAll(Set.of("address", "displayName", "language"))
                || values.values().stream().anyMatch(value -> !(value instanceof String))) throw new IllegalArgumentException("Invalid sending identity.");
        return new TrustedSendingIdentity((String) values.get("address"), (String) values.get("displayName"), (String) values.get("replyTo"), (String) values.get("language"));
    }
    static String line(String value, int maximum) {
        if (value == null || value.isBlank() || value.length() > maximum || value.codePoints().anyMatch(point -> Character.isISOControl(point) || point >= 0xD800 && point <= 0xDFFF))
            throw new IllegalArgumentException("Invalid message header.");
        return value;
    }
}
