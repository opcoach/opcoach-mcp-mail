package org.opcoach.mailmcp.mail;

import org.junit.jupiter.api.Test;
import org.opcoach.mailmcp.config.MailLimits;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MailQueryParserTest {

    @Test
    void selectsBodyFormatsWithExplicitPrecedenceAndLegacyDefaults() {
        var parser = new MailQueryParser(MailLimits.DEFAULTS);
        assertEquals(BodyFormat.TEXT, parser.getMessage(Map.of("uid", "1")).effectiveFormat());
        assertEquals(BodyFormat.BOTH, parser.getMessage(Map.of("uid", "1", "includeHtml", true)).effectiveFormat());
        for (String format : new String[]{"text", "html", "both"}) {
            for (boolean legacy : new boolean[]{true, false}) {
                assertEquals(BodyFormat.valueOf(format.toUpperCase(java.util.Locale.ROOT)),
                        parser.getMessage(Map.of("uid", "1", "bodyFormat", format, "includeHtml", legacy)).effectiveFormat());
            }
        }
        var query = parser.getMessage(Map.of("uid", "1", "maxBodyBytes", 100_000, "maxHtmlBytes", 500_000));
        assertEquals(100_000, query.maxBodyBytes());
        assertEquals(500_000, query.maxHtmlBytes());
        assertEquals(12_000, parser.getMessage(Map.of("uid", "1")).maxBodyBytes());
        assertEquals(20_000, parser.getMessage(Map.of("uid", "1")).maxHtmlBytes());
    }

    @Test
    void rejectsInvalidFormatsTypesAndBodyLimitsInsteadOfClamping() {
        var parser = new MailQueryParser(MailLimits.DEFAULTS);
        for (Object value : new Object[]{"", "HTML", "markdown", 1, true}) {
            assertThrows(IllegalArgumentException.class,
                    () -> parser.getMessage(Map.of("uid", "1", "bodyFormat", value)));
        }
        for (String key : new String[]{"maxBodyBytes", "maxHtmlBytes"}) {
            for (Object value : new Object[]{0, -1, 1.5, 500_001, Long.MAX_VALUE, "12000", true, Double.NaN}) {
                var exception = assertThrows(IllegalArgumentException.class,
                        () -> parser.getMessage(Map.of("uid", "1", key, value)));
                assertTrue(exception.getMessage().contains(key));
            }
        }
        assertThrows(IllegalArgumentException.class,
                () -> parser.getMessage(Map.of("uid", "1", "maxBodyBytes", 100_001)));
        assertThrows(IllegalArgumentException.class,
                () -> parser.getMessage(Map.of("uid", "1", "includeHtml", "true")));
        for (String key : new String[]{"bodyFormat", "maxBodyBytes", "maxHtmlBytes", "includeHtml"}) {
            var args = new java.util.HashMap<String, Object>();
            args.put("uid", "1");
            args.put(key, null);
            assertThrows(IllegalArgumentException.class, () -> parser.getMessage(args));
        }
    }

    @Test
    void usesProfileDefaultsWithoutTreatingThemAsRequestCeilings() {
        var properties = new java.util.Properties();
        properties.setProperty("limits.maxBodyBytes", "2000");
        properties.setProperty("limits.maxHtmlBytes", "3000");
        var parser = new MailQueryParser(MailLimits.from(properties));
        var defaults = parser.getMessage(Map.of("uid", "1"));
        assertEquals(2000, defaults.maxBodyBytes());
        assertEquals(3000, defaults.maxHtmlBytes());
        assertEquals(4000, parser.getMessage(Map.of("uid", "1", "maxHtmlBytes", 4000)).maxHtmlBytes());
        properties.setProperty("limits.maxSourceBytes", "10485761");
        assertThrows(org.opcoach.mailmcp.config.ConfigurationException.class, () -> MailLimits.from(properties));
    }

    @Test
    void parsesDateRangeAndUidCursor() {
        MailQueryParser parser = new MailQueryParser(MailLimits.DEFAULTS);

        SearchMessagesQuery query = parser.search(Map.of(
                "since", "2024-02-01",
                "until", "2024-02-29",
                "limit", 5,
                "beforeUid", "42"
        ));

        assertEquals("2024-02-01", query.since().toString());
        assertEquals("2024-02-29", query.until().toString());
        assertEquals(5, query.limit());
        assertEquals(42L, query.beforeUid());
    }

    @Test
    void rejectsInvertedDateRange() {
        MailQueryParser parser = new MailQueryParser(MailLimits.DEFAULTS);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> parser.search(Map.of(
                "since", "2024-03-01",
                "until", "2024-02-29"
        )));

        assertEquals("since must be on or before until.", exception.getMessage());
    }

    @Test
    void rejectsInvalidUidCursor() {
        MailQueryParser parser = new MailQueryParser(MailLimits.DEFAULTS);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> parser.search(Map.of(
                "beforeUid", "0"
        )));

        assertEquals("beforeUid must be a positive IMAP integer.", exception.getMessage());
    }
}
