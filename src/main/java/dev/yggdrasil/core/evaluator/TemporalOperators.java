package dev.yggdrasil.core.evaluator;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

/**
 * Temporal evaluators supporting ISO-8601 instants/dates, rolling recency checks,
 * time-of-day windows (including overnight wrap-around), and day-of-week matching.
 */
public final class TemporalOperators {

    private TemporalOperators() {
    }

    static boolean isBefore(Object actual, Object expected) {
        Instant a = parseInstant(actual);
        Instant e = parseInstant(expected);
        return a != null && e != null && a.isBefore(e);
    }

    static boolean isAfter(Object actual, Object expected) {
        Instant a = parseInstant(actual);
        Instant e = parseInstant(expected);
        return a != null && e != null && a.isAfter(e);
    }

    static boolean isBetweenDates(Object actual, Object expected) {
        Instant a = parseInstant(actual);
        if (a == null) {
            return false;
        }
        List<Object> bounds = DefaultOperators.toList(expected);
        if (bounds.size() != 2) {
            return false;
        }
        Instant start = parseInstant(bounds.get(0));
        Instant end = parseInstant(bounds.get(1));
        return start != null && end != null && !a.isBefore(start) && !a.isAfter(end);
    }

    static boolean withinLast(Object actual, Object expected, EvaluationContext ctx) {
        Instant a = parseInstant(actual);
        Duration duration = parseDuration(expected);
        if (a == null || duration == null || ctx == null) {
            return false;
        }
        Instant now = ctx.evaluationTime();
        Instant earliest = now.minus(duration);
        return !a.isAfter(now) && !a.isBefore(earliest);
    }

    static boolean olderThan(Object actual, Object expected, EvaluationContext ctx) {
        Instant a = parseInstant(actual);
        Duration duration = parseDuration(expected);
        if (a == null || duration == null || ctx == null) {
            return false;
        }
        Instant cutoff = ctx.evaluationTime().minus(duration);
        return a.isBefore(cutoff);
    }

    /**
     * Checks whether the time-of-day of {@code actual} falls within {@code [start, end]}.
     * Supports overnight wrap-around ranges such as {@code ["22:00", "05:00"]}.
     */
    static boolean timeOfDayBetween(Object actual, Object expected) {
        LocalTime time = parseLocalTime(actual);
        if (time == null) {
            return false;
        }
        List<Object> bounds = DefaultOperators.toList(expected);
        if (bounds.size() != 2) {
            return false;
        }
        LocalTime start = parseLocalTime(bounds.get(0));
        LocalTime end = parseLocalTime(bounds.get(1));
        if (start == null || end == null) {
            return false;
        }
        if (!start.isAfter(end)) {
            return !time.isBefore(start) && !time.isAfter(end);
        }
        // Overnight wrap-around (e.g. 22:00 -> 05:00)
        return !time.isBefore(start) || !time.isAfter(end);
    }

    static boolean dayOfWeekIn(Object actual, Object expected) {
        DayOfWeek day = parseDayOfWeek(actual);
        if (day == null) {
            return false;
        }
        List<Object> allowed = DefaultOperators.toList(expected);
        for (Object item : allowed) {
            DayOfWeek candidate = parseDayOfWeekName(item);
            if (candidate == day) {
                return true;
            }
        }
        return false;
    }

    public static Instant parseInstant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof OffsetDateTime odt) {
            return odt.toInstant();
        }
        if (value instanceof ZonedDateTime zdt) {
            return zdt.toInstant();
        }
        if (value instanceof LocalDateTime ldt) {
            return ldt.toInstant(ZoneOffset.UTC);
        }
        if (value instanceof LocalDate ld) {
            return ld.atStartOfDay(ZoneOffset.UTC).toInstant();
        }
        if (value instanceof CharSequence seq) {
            String s = seq.toString().trim();
            if (s.isEmpty()) {
                return null;
            }
            try {
                return Instant.parse(s);
            } catch (DateTimeParseException ignored) {
            }
            try {
                return OffsetDateTime.parse(s).toInstant();
            } catch (DateTimeParseException ignored) {
            }
            try {
                return LocalDateTime.parse(s).toInstant(ZoneOffset.UTC);
            } catch (DateTimeParseException ignored) {
            }
            try {
                return LocalDate.parse(s).atStartOfDay(ZoneOffset.UTC).toInstant();
            } catch (DateTimeParseException ignored) {
            }
        }
        return null;
    }

    /**
     * Parses a non-negative duration from a {@link Duration}, numeric seconds,
     * ISO-8601 duration/period ({@code "PT30M"}, {@code "P7D"}), or compact shorthand
     * ({@code "90s"}, {@code "30m"}, {@code "24h"}, {@code "7d"}).
     */
    public static Duration parseDuration(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Duration d) {
            return d.isNegative() ? null : d;
        }
        if (value instanceof Number num) {
            long seconds = num.longValue();
            return seconds < 0 ? null : Duration.ofSeconds(seconds);
        }
        if (value instanceof CharSequence seq) {
            String s = seq.toString().trim();
            if (s.isEmpty()) {
                return null;
            }
            try {
                Duration d = Duration.parse(s);
                return d.isNegative() ? null : d;
            } catch (DateTimeParseException ignored) {
            }
            if (s.startsWith("P") && !s.contains("T")) {
                try {
                    Period p = Period.parse(s);
                    if (p.getYears() == 0 && p.getMonths() == 0 && p.getDays() >= 0) {
                        return Duration.ofDays(p.getDays());
                    }
                } catch (DateTimeParseException ignored) {
                }
            }
            return parseCompactDuration(s);
        }
        return null;
    }

    private static Duration parseCompactDuration(String s) {
        if (s.length() < 2) {
            return null;
        }
        char unit = Character.toLowerCase(s.charAt(s.length() - 1));
        String numPart = s.substring(0, s.length() - 1);
        long amount;
        try {
            amount = Long.parseLong(numPart);
        } catch (NumberFormatException e) {
            return null;
        }
        if (amount < 0) {
            return null;
        }
        return switch (unit) {
            case 's' -> Duration.ofSeconds(amount);
            case 'm' -> Duration.ofMinutes(amount);
            case 'h' -> Duration.ofHours(amount);
            case 'd' -> Duration.ofDays(amount);
            default -> null;
        };
    }

    public static boolean isValidTimeOfDay(Object value) {
        return parseLocalTime(value) != null;
    }

    public static boolean isValidDayOfWeek(Object value) {
        return parseDayOfWeekName(value) != null;
    }

    private static LocalTime parseLocalTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalTime lt) {
            return lt;
        }
        if (value instanceof LocalDateTime ldt) {
            return ldt.toLocalTime();
        }
        if (value instanceof OffsetDateTime odt) {
            return odt.toLocalTime();
        }
        if (value instanceof ZonedDateTime zdt) {
            return zdt.toLocalTime();
        }
        if (value instanceof Instant instant) {
            return instant.atOffset(ZoneOffset.UTC).toLocalTime();
        }
        if (value instanceof CharSequence seq) {
            String s = seq.toString().trim();
            try {
                return LocalTime.parse(s);
            } catch (DateTimeParseException ignored) {
            }
            try {
                return OffsetDateTime.parse(s).toLocalTime();
            } catch (DateTimeParseException ignored) {
            }
            try {
                return LocalDateTime.parse(s).toLocalTime();
            } catch (DateTimeParseException ignored) {
            }
            Instant instant = parseInstant(s);
            if (instant != null) {
                return instant.atOffset(ZoneOffset.UTC).toLocalTime();
            }
        }
        return null;
    }

    private static DayOfWeek parseDayOfWeek(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof DayOfWeek dow) {
            return dow;
        }
        if (value instanceof LocalDate ld) {
            return ld.getDayOfWeek();
        }
        if (value instanceof LocalDateTime ldt) {
            return ldt.getDayOfWeek();
        }
        if (value instanceof OffsetDateTime odt) {
            return odt.getDayOfWeek();
        }
        if (value instanceof ZonedDateTime zdt) {
            return zdt.getDayOfWeek();
        }
        if (value instanceof Instant instant) {
            return instant.atOffset(ZoneOffset.UTC).getDayOfWeek();
        }
        DayOfWeek byName = parseDayOfWeekName(value);
        if (byName != null) {
            return byName;
        }
        Instant instant = parseInstant(value);
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC).getDayOfWeek();
    }

    private static DayOfWeek parseDayOfWeekName(Object value) {
        if (value instanceof DayOfWeek dow) {
            return dow;
        }
        if (value instanceof CharSequence seq) {
            String upper = seq.toString().trim().toUpperCase(Locale.ROOT);
            try {
                return DayOfWeek.valueOf(upper);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return null;
    }
}
