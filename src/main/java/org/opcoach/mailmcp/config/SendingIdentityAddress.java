/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.config;

import java.net.IDN;
import java.util.Locale;

/** Exact single sender address validation shared by inventory and the non-content probe. */
public final class SendingIdentityAddress {
    private SendingIdentityAddress() { }
    /** Preserves local-part case and provider semantics; rejects headers, display names and multiple addresses. */
    public static String normalize(String value) {
        if (value == null || value.length() > 254 || value.codePoints().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("invalid_address");
        String text = value.strip(); int at = text.lastIndexOf('@');
        if (at < 1 || at != text.indexOf('@') || at > 64 || !text.substring(0, at).matches("[A-Za-z0-9!#$%&'*+/=?^_`{|}~.-]+")
                || text.startsWith(".") || text.charAt(at - 1) == '.' || text.substring(0, at).contains("..")) throw new IllegalArgumentException("invalid_address");
        String domain;
        try { domain = IDN.toASCII(text.substring(at + 1), IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT); }
        catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("invalid_address"); }
        if (domain.isEmpty() || domain.endsWith(".") || domain.length() > 253 || text.substring(0, at).length() + domain.length() + 1 > 254) throw new IllegalArgumentException("invalid_address");
        return text.substring(0, at) + "@" + domain;
    }
}
