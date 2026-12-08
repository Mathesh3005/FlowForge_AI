package com.flowforge.backend.common;

import java.util.UUID;
import java.util.regex.Pattern;

public final class CorrelationIds {

    private static final Pattern UUID_FORMAT = Pattern.compile(
            "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private CorrelationIds() {
    }

    public static String normalizeIfValid(String value) {
        return value != null && UUID_FORMAT.matcher(value).matches()
                ? UUID.fromString(value).toString() : null;
    }
}
