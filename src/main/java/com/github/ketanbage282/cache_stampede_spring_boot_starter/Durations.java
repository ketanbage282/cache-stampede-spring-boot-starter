package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.time.Duration;
import java.time.format.DateTimeParseException;

final class Durations {

    private Durations() {
    }

    /** Parses "500ms", "2s", "3m", "1h" or an ISO-8601 value like "PT1M30S". Blank returns the fallback. */
    static Duration parse(String text, Duration fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        String value = text.trim().toLowerCase();
        try {
            if (value.startsWith("p")) {
                return Duration.parse(value.toUpperCase());
            }
            if (value.endsWith("ms")) {
                return Duration.ofMillis(number(value, 2));
            }
            if (value.endsWith("s")) {
                return Duration.ofSeconds(number(value, 1));
            }
            if (value.endsWith("m")) {
                return Duration.ofMinutes(number(value, 1));
            }
            if (value.endsWith("h")) {
                return Duration.ofHours(number(value, 1));
            }
            return Duration.ofMillis(Long.parseLong(value)); // a plain number means milliseconds
        } catch (NumberFormatException | DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid duration '" + text
                    + "'. Use values like 500ms, 2s, 3m, 1h or PT30S", e);
        }
    }

    private static long number(String value, int suffixLength) {
        return Long.parseLong(value.substring(0, value.length() - suffixLength).trim());
    }
}