package dev.yggdrasil.core.profiling;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Single-call paginated result of an {@link EventQuery}, carrying the requested page of
 * {@code items} along with global {@code totalMatched}, inline {@code aggregations}, and
 * {@code facets} computed across all matched events.
 */
public record EventPage(
    List<EventRecord> items,
    long totalMatched,
    int offset,
    int limit,
    Map<String, Object> aggregations,
    Map<String, Map<String, Long>> facets
) {

    public EventPage {
        items = items == null ? List.of() : List.copyOf(items);
        aggregations = aggregations == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(aggregations));
        if (facets == null) {
            facets = Map.of();
        } else {
            Map<String, Map<String, Long>> copy = new LinkedHashMap<>();
            facets.forEach((k, v) -> copy.put(k, Collections.unmodifiableMap(new LinkedHashMap<>(v))));
            facets = Collections.unmodifiableMap(copy);
        }
    }

    public boolean hasMore() {
        return (long) offset + items.size() < totalMatched;
    }
}
