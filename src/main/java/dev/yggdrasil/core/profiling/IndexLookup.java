package dev.yggdrasil.core.profiling;

import java.time.Instant;
import java.util.List;

/**
 * Coalesced index lookup descriptor passed to {@link EventStore#findBatch} so multiple
 * counters and precedents sharing or spanning entity indexes can be fetched in a single call.
 */
public record IndexLookup(
    List<String> indexFields,
    List<Object> indexValues,
    Instant fromInclusive,
    Instant toInclusive,
    String excludeEventId
) {

    public IndexLookup {
        indexFields = indexFields == null ? List.of() : List.copyOf(indexFields);
        indexValues = indexValues == null ? List.of() : List.copyOf(indexValues);
    }
}
