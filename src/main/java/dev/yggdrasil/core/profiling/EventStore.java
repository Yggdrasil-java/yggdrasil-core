package dev.yggdrasil.core.profiling;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Pluggable event history store powering real-time {@link CounterDefinition} and
 * {@link PrecedentDefinition} lookups with support for single and composite entity indexes.
 */
public interface EventStore {

    /**
     * Records an evaluated event into history.
     */
    void record(EventRecord event);

    /**
     * Hints that the store should maintain an index on {@code indexFields} for fast lookups.
     */
    default void registerIndex(String mandatorId, List<String> indexFields) {
        // Optional optimization hook for indexed stores
    }

    /**
     * Batch lookup allowing adapters (in-memory, SQLite, Redis) to fetch timelines for multiple
     * coalesced entity indexes in a single round-trip instead of N+1 queries.
     * <p>
     * The returned list is positionally aligned with {@code lookups}.
     */
    default List<List<EventRecord>> findBatch(String mandatorId, List<IndexLookup> lookups) {
        if (lookups == null || lookups.isEmpty()) {
            return List.of();
        }
        List<List<EventRecord>> results = new java.util.ArrayList<>(lookups.size());
        for (IndexLookup lookup : lookups) {
            results.add(findWindow(
                mandatorId,
                lookup.indexFields(),
                lookup.indexValues(),
                lookup.fromInclusive(),
                lookup.toInclusive(),
                lookup.excludeEventId()
            ));
        }
        return results;
    }

    /**
     * Returns whether an index on {@code indexFields} is already materialized for fast lookups.
     */
    default boolean hasIndex(String mandatorId, List<String> indexFields) {
        return false;
    }

    /**
     * Finds all recorded events for a mandator within {@code [fromInclusive, toInclusive]}
     * (either bound may be {@code null} for open-ended queries). Used by {@link EventSearchService}.
     */
    List<EventRecord> findByTimeRange(
        String mandatorId,
        Instant fromInclusive,
        Instant toInclusive
    );

    /**
     * Finds prior events for a mandator matching all {@code indexFields == indexValues}
     * within {@code [fromInclusive, toInclusive]}, excluding {@code excludeEventId}.
     */
    List<EventRecord> findWindow(
        String mandatorId,
        List<String> indexFields,
        List<Object> indexValues,
        Instant fromInclusive,
        Instant toInclusive,
        String excludeEventId
    );

    /**
     * Finds the most recent prior event for a mandator matching all {@code indexFields == indexValues}
     * within {@code [earliestInclusive, beforeOrAt]}, excluding {@code excludeEventId}.
     */
    Optional<EventRecord> findLatest(
        String mandatorId,
        List<String> indexFields,
        List<Object> indexValues,
        Instant earliestInclusive,
        Instant beforeOrAt,
        String excludeEventId
    );

    default List<EventRecord> findWindow(
        String mandatorId,
        String indexField,
        Object indexValue,
        Instant fromInclusive,
        Instant toInclusive,
        String excludeEventId
    ) {
        if (indexField == null || indexValue == null) {
            return List.of();
        }
        return findWindow(mandatorId, List.of(indexField), List.of(indexValue), fromInclusive, toInclusive, excludeEventId);
    }

    default Optional<EventRecord> findLatest(
        String mandatorId,
        String indexField,
        Object indexValue,
        Instant earliestInclusive,
        Instant beforeOrAt,
        String excludeEventId
    ) {
        if (indexField == null || indexValue == null) {
            return Optional.empty();
        }
        return findLatest(mandatorId, List.of(indexField), List.of(indexValue), earliestInclusive, beforeOrAt, excludeEventId);
    }

    static EventStore inMemory() {
        return new InMemoryEventStore();
    }
}
