package dev.yggdrasil.core.profiling;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Thread-safe, per-mandator storage partition holding the master event log, materialized
 * {@link EntityEventIndex}es, and retention eviction state for {@link InMemoryEventStore}.
 */
final class MandatorEventBucket {

    private final RetentionPolicy policy;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Deque<EventRecord> masterLog = new ArrayDeque<>();
    private final Map<List<String>, EntityEventIndex> indexes = new HashMap<>();
    private Instant latestTimestamp;

    MandatorEventBucket(RetentionPolicy policy) {
        this.policy = policy;
    }

    int size() {
        lock.readLock().lock();
        try {
            return masterLog.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    void ensureIndex(List<String> indexFields) {
        lock.readLock().lock();
        try {
            if (indexes.containsKey(indexFields)) {
                return;
            }
        } finally {
            lock.readLock().unlock();
        }

        lock.writeLock().lock();
        try {
            createIndexIfAbsentLocked(indexFields);
        } finally {
            lock.writeLock().unlock();
        }
    }

    void record(EventRecord event) {
        lock.writeLock().lock();
        try {
            if (latestTimestamp == null || event.timestamp().isAfter(latestTimestamp)) {
                latestTimestamp = event.timestamp();
            }

            masterLog.addLast(event);
            for (EntityEventIndex index : indexes.values()) {
                index.add(event);
            }

            evictLocked();
        } finally {
            lock.writeLock().unlock();
        }
    }

    boolean hasIndex(List<String> indexFields) {
        lock.readLock().lock();
        try {
            return indexes.containsKey(indexFields);
        } finally {
            lock.readLock().unlock();
        }
    }

    List<List<EventRecord>> findBatch(List<IndexLookup> lookups) {
        for (IndexLookup lookup : lookups) {
            if (lookup != null && !lookup.indexFields().isEmpty()) {
                ensureIndex(lookup.indexFields());
            }
        }
        lock.readLock().lock();
        try {
            List<List<EventRecord>> results = new ArrayList<>(lookups.size());
            for (IndexLookup lookup : lookups) {
                if (lookup == null || lookup.indexFields().isEmpty()
                    || lookup.indexFields().size() != lookup.indexValues().size()) {
                    results.add(List.of());
                    continue;
                }
                CompositeIndexKey key = CompositeIndexKey.fromValues(lookup.indexValues());
                if (key == null) {
                    results.add(List.of());
                    continue;
                }
                results.add(sliceTimelineLocked(
                    lookup.indexFields(),
                    key,
                    lookup.fromInclusive(),
                    lookup.toInclusive(),
                    lookup.excludeEventId()
                ));
            }
            return results;
        } finally {
            lock.readLock().unlock();
        }
    }

    List<EventRecord> findByTimeRange(Instant fromInclusive, Instant toInclusive) {
        lock.readLock().lock();
        try {
            List<EventRecord> result = new ArrayList<>();
            for (EventRecord candidate : masterLog) {
                Instant timestamp = candidate.timestamp();
                if (fromInclusive != null && timestamp.isBefore(fromInclusive)) {
                    continue;
                }
                if (toInclusive != null && timestamp.isAfter(toInclusive)) {
                    continue;
                }
                result.add(candidate);
            }
            return result;
        } finally {
            lock.readLock().unlock();
        }
    }

    List<EventRecord> findWindow(
        List<String> indexFields,
        List<Object> indexValues,
        Instant fromInclusive,
        Instant toInclusive,
        String excludeEventId
    ) {
        CompositeIndexKey key = CompositeIndexKey.fromValues(indexValues);
        if (key == null) {
            return List.of();
        }

        ensureIndex(indexFields);

        lock.readLock().lock();
        try {
            return sliceTimelineLocked(indexFields, key, fromInclusive, toInclusive, excludeEventId);
        } finally {
            lock.readLock().unlock();
        }
    }

    Optional<EventRecord> findLatest(
        List<String> indexFields,
        List<Object> indexValues,
        Instant earliestInclusive,
        Instant beforeOrAt,
        String excludeEventId
    ) {
        CompositeIndexKey key = CompositeIndexKey.fromValues(indexValues);
        if (key == null) {
            return Optional.empty();
        }

        ensureIndex(indexFields);

        lock.readLock().lock();
        try {
            EntityEventIndex index = indexes.get(indexFields);
            if (index == null) {
                return Optional.empty();
            }
            List<EventRecord> timeline = index.timelineFor(key);
            if (timeline == null || timeline.isEmpty()) {
                return Optional.empty();
            }

            for (int i = timeline.size() - 1; i >= 0; i--) {
                EventRecord candidate = timeline.get(i);
                Instant timestamp = candidate.timestamp();
                if (beforeOrAt != null && timestamp.isAfter(beforeOrAt)) {
                    continue;
                }
                if (earliestInclusive != null && timestamp.isBefore(earliestInclusive)) {
                    break;
                }
                if (excludeEventId != null && excludeEventId.equals(candidate.eventId())) {
                    continue;
                }
                return Optional.of(candidate);
            }
            return Optional.empty();
        } finally {
            lock.readLock().unlock();
        }
    }

    private List<EventRecord> sliceTimelineLocked(
        List<String> indexFields,
        CompositeIndexKey key,
        Instant fromInclusive,
        Instant toInclusive,
        String excludeEventId
    ) {
        EntityEventIndex index = indexes.get(indexFields);
        if (index == null) {
            return List.of();
        }
        List<EventRecord> timeline = index.timelineFor(key);
        if (timeline == null || timeline.isEmpty()) {
            return List.of();
        }

        List<EventRecord> result = new ArrayList<>();
        int startIndex = fromInclusive == null ? 0 : lowerBound(timeline, fromInclusive);
        for (int i = startIndex; i < timeline.size(); i++) {
            EventRecord candidate = timeline.get(i);
            Instant timestamp = candidate.timestamp();
            if (toInclusive != null && timestamp.isAfter(toInclusive)) {
                break;
            }
            if (excludeEventId != null && excludeEventId.equals(candidate.eventId())) {
                continue;
            }
            result.add(candidate);
        }
        return result;
    }

    private void createIndexIfAbsentLocked(List<String> indexFields) {
        if (indexes.containsKey(indexFields)) {
            return;
        }
        EntityEventIndex index = new EntityEventIndex(indexFields);
        for (EventRecord existing : masterLog) {
            index.add(existing);
        }
        indexes.put(indexFields, index);
    }

    private void evictLocked() {
        if (policy.maxEventsPerMandator() > 0) {
            while (masterLog.size() > policy.maxEventsPerMandator()) {
                EventRecord evicted = masterLog.pollFirst();
                if (evicted != null) {
                    removeFromIndexesLocked(evicted);
                }
            }
        }

        if (policy.maxEventAge() != null && !policy.maxEventAge().isNegative() && latestTimestamp != null) {
            Instant cutoff = latestTimestamp.minus(policy.maxEventAge());
            while (!masterLog.isEmpty() && masterLog.peekFirst().timestamp().isBefore(cutoff)) {
                EventRecord evicted = masterLog.pollFirst();
                if (evicted != null) {
                    removeFromIndexesLocked(evicted);
                }
            }
        }
    }

    private void removeFromIndexesLocked(EventRecord event) {
        for (EntityEventIndex index : indexes.values()) {
            index.remove(event);
        }
    }

    private static int lowerBound(List<EventRecord> timeline, Instant target) {
        int low = 0;
        int high = timeline.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (timeline.get(mid).timestamp().isBefore(target)) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }
}
