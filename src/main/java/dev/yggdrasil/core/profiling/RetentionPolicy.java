package dev.yggdrasil.core.profiling;

import java.time.Duration;

/**
 * Retention and eviction settings for an {@link InMemoryEventStore} to prevent unbounded memory growth.
 *
 * @param maxEventAge          maximum age relative to the newest recorded event timestamp for a mandator ({@code null} = unlimited)
 * @param maxEventsPerMandator maximum number of retained events per mandator ({@code <= 0} = unlimited)
 */
public record RetentionPolicy(
    Duration maxEventAge,
    int maxEventsPerMandator
) {

    public static RetentionPolicy unbounded() {
        return new RetentionPolicy(null, 0);
    }

    public static RetentionPolicy defaultProduction() {
        return new RetentionPolicy(Duration.ofHours(24), 100_000);
    }

    public static RetentionPolicy of(Duration maxEventAge, int maxEventsPerMandator) {
        return new RetentionPolicy(maxEventAge, maxEventsPerMandator);
    }
}
