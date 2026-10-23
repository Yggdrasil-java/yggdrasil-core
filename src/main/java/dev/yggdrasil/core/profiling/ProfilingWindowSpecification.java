package dev.yggdrasil.core.profiling;

import java.time.Instant;

/**
 * Tracks the widest coalesced lookback window required for a shared set of profiling index fields.
 */
final class ProfilingWindowSpecification {

    private long maxSeconds = 0L;
    private boolean unbounded = false;

    void includeSeconds(long seconds) {
        if (seconds > maxSeconds) {
            maxSeconds = seconds;
        }
    }

    void markUnbounded() {
        this.unbounded = true;
    }

    Instant resolveFromInclusive(Instant eventTime) {
        return unbounded ? null : eventTime.minusSeconds(maxSeconds);
    }
}
