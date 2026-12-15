package com.miroir.infrastructure.security;

import java.util.Locale;
import java.util.regex.Pattern;

/** Environment values follow jsonwebtoken's string duration (ms) convention. */
public final class JwtLifetime {
    private JwtLifetime() {}

    private static final Pattern VALUE =
            Pattern.compile(
                    "^(-?(?:\\d+)?\\.?\\d+)\\s*(milliseconds?|msecs?|ms|seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h|days?|d|weeks?|w|years?|yrs?|y)?$",
                    Pattern.CASE_INSENSITIVE);

    public static long seconds(String input) {
        if (input == null || input.length() > 100)
            throw new IllegalArgumentException("Invalid JWT expiry duration");
        var match = VALUE.matcher(input);
        if (!match.matches()) throw new IllegalArgumentException("Invalid JWT expiry duration");
        String unit = match.group(2) == null ? "ms" : match.group(2).toLowerCase(Locale.ROOT);
        double scale =
                switch (unit) {
                    case "years", "year", "yrs", "yr", "y" -> 365.25 * 86400000;
                    case "weeks", "week", "w" -> 7 * 86400000;
                    case "days", "day", "d" -> 86400000;
                    case "hours", "hour", "hrs", "hr", "h" -> 3600000;
                    case "minutes", "minute", "mins", "min", "m" -> 60000;
                    case "seconds", "second", "secs", "sec", "s" -> 1000;
                    default -> 1;
                };
        return (long) Math.floor(Double.parseDouble(match.group(1)) * scale / 1000);
    }
}
