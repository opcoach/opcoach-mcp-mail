package org.opcoach.mailmcp.config;

import java.util.Properties;

public record MailLimits(
        int defaultSearchLimit,
        int maxSearchLimit,
        int snippetBytes,
        int maxBodyBytes,
        int maxHtmlBytes,
        int maxAttachmentBytes,
        int maxResultBytes,
        int maxSourceBytes
) {

    public static final int BODY_BYTES_CEILING = 100_000;
    public static final int HTML_BYTES_CEILING = 500_000;
    public static final int SOURCE_BYTES_CEILING = 10 * 1024 * 1024;
    public static final int MESSAGE_RESULT_BYTES = 4_000_000;

    public static final MailLimits DEFAULTS = new MailLimits(
            10,
            25,
            500,
            12_000,
            20_000,
            5 * 1024 * 1024,
            100_000,
            SOURCE_BYTES_CEILING
    );

    public MailLimits(int defaultSearchLimit, int maxSearchLimit, int snippetBytes, int maxBodyBytes,
                      int maxHtmlBytes, int maxAttachmentBytes, int maxResultBytes) {
        this(defaultSearchLimit, maxSearchLimit, snippetBytes, maxBodyBytes, maxHtmlBytes,
                maxAttachmentBytes, maxResultBytes, SOURCE_BYTES_CEILING);
    }

    public MailLimits {
        requirePositive(defaultSearchLimit, "limits.defaultSearchLimit");
        requirePositive(maxSearchLimit, "limits.maxSearchLimit");
        requirePositive(snippetBytes, "limits.snippetBytes");
        requirePositive(maxBodyBytes, "limits.maxBodyBytes");
        requirePositive(maxHtmlBytes, "limits.maxHtmlBytes");
        requirePositive(maxAttachmentBytes, "limits.maxAttachmentBytes");
        requirePositive(maxResultBytes, "limits.maxResultBytes");
        requireBounded(maxBodyBytes, BODY_BYTES_CEILING, "limits.maxBodyBytes");
        requireBounded(maxHtmlBytes, HTML_BYTES_CEILING, "limits.maxHtmlBytes");
        requireBounded(maxSourceBytes, SOURCE_BYTES_CEILING, "limits.maxSourceBytes");
        if (defaultSearchLimit > maxSearchLimit) {
            throw new ConfigurationException("limits.defaultSearchLimit must not exceed limits.maxSearchLimit.");
        }
    }

    public static MailLimits from(Properties properties) {
        return new MailLimits(
                intValue(properties, "limits.defaultSearchLimit", DEFAULTS.defaultSearchLimit),
                intValue(properties, "limits.maxSearchLimit", DEFAULTS.maxSearchLimit),
                intValue(properties, "limits.snippetBytes", DEFAULTS.snippetBytes),
                intValue(properties, "limits.maxBodyBytes", DEFAULTS.maxBodyBytes),
                intValue(properties, "limits.maxHtmlBytes", DEFAULTS.maxHtmlBytes),
                intValue(properties, "limits.maxAttachmentBytes", DEFAULTS.maxAttachmentBytes),
                intValue(properties, "limits.maxResultBytes", DEFAULTS.maxResultBytes),
                intValue(properties, "limits.maxSourceBytes", DEFAULTS.maxSourceBytes)
        );
    }

    public int boundedSearchLimit(Integer requestedLimit) {
        if (requestedLimit == null || requestedLimit <= 0) {
            return defaultSearchLimit;
        }
        return Math.min(requestedLimit, maxSearchLimit);
    }

    private static int intValue(Properties properties, String key, int defaultValue) {
        String rawValue = properties.getProperty(key);
        if (rawValue == null || rawValue.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(rawValue.trim());
        } catch (NumberFormatException exception) {
            throw new ConfigurationException("Invalid integer value for " + key + ": " + rawValue);
        }
    }

    private static void requirePositive(int value, String field) {
        if (value <= 0) {
            throw new ConfigurationException(field + " must be strictly positive.");
        }
    }

    private static void requireBounded(int value, int ceiling, String field) {
        if (value < 1 || value > ceiling) {
            throw new ConfigurationException(field + " must be between 1 and " + ceiling + " bytes.");
        }
    }
}
