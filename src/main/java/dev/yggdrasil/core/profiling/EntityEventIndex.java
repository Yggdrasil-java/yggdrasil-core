package dev.yggdrasil.core.profiling;

import dev.yggdrasil.core.resolver.FieldPath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Materialized inverted hash index maintaining chronologically ordered event timelines
 * per {@link CompositeIndexKey} for a single set of index fields.
 */
final class EntityEventIndex {

    private final List<FieldPath> parsedPaths;
    private final Map<CompositeIndexKey, List<EventRecord>> byKey = new HashMap<>();

    EntityEventIndex(List<String> indexFields) {
        List<FieldPath> paths = new ArrayList<>(indexFields.size());
        for (String field : indexFields) {
            paths.add(FieldPath.parse(field));
        }
        this.parsedPaths = List.copyOf(paths);
    }

    void add(EventRecord event) {
        CompositeIndexKey key = CompositeIndexKey.extractFrom(event, parsedPaths);
        if (key == null) {
            return;
        }
        List<EventRecord> timeline = byKey.computeIfAbsent(key, k -> new ArrayList<>());
        insertSorted(timeline, event);
    }

    void remove(EventRecord event) {
        CompositeIndexKey key = CompositeIndexKey.extractFrom(event, parsedPaths);
        if (key == null) {
            return;
        }
        List<EventRecord> timeline = byKey.get(key);
        if (timeline == null) {
            return;
        }
        timeline.removeIf(e -> e == event || Objects.equals(e.eventId(), event.eventId()));
        if (timeline.isEmpty()) {
            byKey.remove(key);
        }
    }

    List<EventRecord> timelineFor(CompositeIndexKey key) {
        return byKey.get(key);
    }

    private static void insertSorted(List<EventRecord> timeline, EventRecord event) {
        int size = timeline.size();
        if (size == 0 || !event.timestamp().isBefore(timeline.get(size - 1).timestamp())) {
            timeline.add(event);
            return;
        }
        int low = 0;
        int high = size - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (timeline.get(mid).timestamp().isAfter(event.timestamp())) {
                high = mid - 1;
            } else {
                low = mid + 1;
            }
        }
        timeline.add(low, event);
    }
}
