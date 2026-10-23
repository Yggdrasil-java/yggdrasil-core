package dev.yggdrasil.core.profiling;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe, indexed in-memory {@link EventStore} with configurable retention/eviction
 * (equivalent to IBM Safer Payments entity indexes in RAM).
 * <p>
 * Maintains inverted hash indexes per {@code (mandatorId, indexFields)} via
 * {@link MandatorEventBucket} and {@link EntityEventIndex} so sliding-window and precedent
 * lookups hit only the matching entity's event timeline instead of scanning all events.
 */
public final class InMemoryEventStore implements EventStore {

    private final RetentionPolicy retentionPolicy;
    private final ConcurrentHashMap<String, MandatorEventBucket> buckets = new ConcurrentHashMap<>();

    public InMemoryEventStore() {
        this(RetentionPolicy.defaultProduction());
    }

    public InMemoryEventStore(RetentionPolicy retentionPolicy) {
        this.retentionPolicy = retentionPolicy == null ? RetentionPolicy.unbounded() : retentionPolicy;
    }

    public static InMemoryEventStore unbounded() {
        return new InMemoryEventStore(RetentionPolicy.unbounded());
    }

    public static InMemoryEventStore withRetention(RetentionPolicy policy) {
        return new InMemoryEventStore(policy);
    }

    public RetentionPolicy retentionPolicy() {
        return retentionPolicy;
    }

    /**
     * Returns the number of currently retained events for a mandator (useful for monitoring and tests).
     */
    public int size(String mandatorId) {
        MandatorEventBucket bucket = buckets.get(scopeKey(mandatorId));
        return bucket == null ? 0 : bucket.size();
    }

    @Override
    public void registerIndex(String mandatorId, List<String> indexFields) {
        if (indexFields == null || indexFields.isEmpty()) {
            return;
        }
        MandatorEventBucket bucket = buckets.computeIfAbsent(scopeKey(mandatorId), k -> new MandatorEventBucket(retentionPolicy));
        bucket.ensureIndex(List.copyOf(indexFields));
    }

    @Override
    public void record(EventRecord event) {
        Objects.requireNonNull(event, "event must not be null");
        MandatorEventBucket bucket = buckets.computeIfAbsent(scopeKey(event.mandatorId()), k -> new MandatorEventBucket(retentionPolicy));
        bucket.record(event);
    }

    @Override
    public boolean hasIndex(String mandatorId, List<String> indexFields) {
        if (indexFields == null || indexFields.isEmpty()) {
            return false;
        }
        MandatorEventBucket bucket = buckets.get(scopeKey(mandatorId));
        return bucket != null && bucket.hasIndex(List.copyOf(indexFields));
    }

    @Override
    public List<List<EventRecord>> findBatch(String mandatorId, List<IndexLookup> lookups) {
        if (lookups == null || lookups.isEmpty()) {
            return List.of();
        }
        MandatorEventBucket bucket = buckets.get(scopeKey(mandatorId));
        if (bucket == null) {
            List<List<EventRecord>> empty = new ArrayList<>(lookups.size());
            for (int i = 0; i < lookups.size(); i++) {
                empty.add(List.of());
            }
            return empty;
        }
        return bucket.findBatch(lookups);
    }

    @Override
    public List<EventRecord> findByTimeRange(String mandatorId, Instant fromInclusive, Instant toInclusive) {
        MandatorEventBucket bucket = buckets.get(scopeKey(mandatorId));
        if (bucket == null) {
            return List.of();
        }
        return bucket.findByTimeRange(fromInclusive, toInclusive);
    }

    @Override
    public List<EventRecord> findWindow(
        String mandatorId,
        List<String> indexFields,
        List<Object> indexValues,
        Instant fromInclusive,
        Instant toInclusive,
        String excludeEventId
    ) {
        if (!isValidQuery(indexFields, indexValues)) {
            return List.of();
        }
        MandatorEventBucket bucket = buckets.get(scopeKey(mandatorId));
        if (bucket == null) {
            return List.of();
        }
        return bucket.findWindow(List.copyOf(indexFields), indexValues, fromInclusive, toInclusive, excludeEventId);
    }

    @Override
    public Optional<EventRecord> findLatest(
        String mandatorId,
        List<String> indexFields,
        List<Object> indexValues,
        Instant earliestInclusive,
        Instant beforeOrAt,
        String excludeEventId
    ) {
        if (!isValidQuery(indexFields, indexValues)) {
            return Optional.empty();
        }
        MandatorEventBucket bucket = buckets.get(scopeKey(mandatorId));
        if (bucket == null) {
            return Optional.empty();
        }
        return bucket.findLatest(List.copyOf(indexFields), indexValues, earliestInclusive, beforeOrAt, excludeEventId);
    }

    private boolean isValidQuery(List<String> indexFields, List<Object> indexValues) {
        if (indexFields == null || indexValues == null || indexFields.isEmpty() || indexFields.size() != indexValues.size()) {
            return false;
        }
        for (Object value : indexValues) {
            if (value == null) {
                return false;
            }
        }
        return true;
    }

    private String scopeKey(String mandatorId) {
        return (mandatorId == null || mandatorId.isBlank()) ? "__DEFAULT__" : mandatorId;
    }
}
