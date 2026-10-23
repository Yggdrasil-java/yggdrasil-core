package dev.yggdrasil.core.profiling;

import dev.yggdrasil.core.evaluator.ConditionEvaluator;
import dev.yggdrasil.core.evaluator.DefaultOperators;
import dev.yggdrasil.core.evaluator.EvaluationContext;
import dev.yggdrasil.core.evaluator.NetworkAndGeoOperators;
import dev.yggdrasil.core.model.ConditionNode;
import dev.yggdrasil.core.resolver.FactContext;
import dev.yggdrasil.core.resolver.FieldPath;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Computes behavioral profiling attributes ({@link CounterDefinition} and {@link PrecedentDefinition})
 * for an incoming {@link EventRecord} using single-call batch window coalescing:
 * <ul>
 *   <li>Groups all counters and precedents by their {@code indexFields}</li>
 *   <li>Coalesces the widest required lookback window per index group</li>
 *   <li>Executes a single {@link EventStore#findBatch} call per evaluation (eliminating N+1 queries)</li>
 *   <li>Slices each counter's rolling window in memory via binary search with zero-copy field access</li>
 * </ul>
 */
public final class ProfilingEngine {

    private final ConditionEvaluator conditionEvaluator;

    public ProfilingEngine(ConditionEvaluator conditionEvaluator) {
        this.conditionEvaluator = Objects.requireNonNull(conditionEvaluator, "conditionEvaluator must not be null");
    }

    public Map<String, Object> computeDerivedAttributes(
        EventRecord currentEvent,
        List<CounterDefinition> counters,
        List<PrecedentDefinition> precedents,
        EventStore eventStore,
        EvaluationContext evalContext
    ) {
        boolean hasCounters = counters != null && !counters.isEmpty();
        boolean hasPrecedents = precedents != null && !precedents.isEmpty();
        if ((!hasCounters && !hasPrecedents) || eventStore == null) {
            return Map.of();
        }

        String effectiveMandator = resolveMandatorId(currentEvent, evalContext);
        Instant eventTime = currentEvent.timestamp();

        // 1. Coalesce widest required lookback per distinct indexFields
        Map<List<String>, ProfilingWindowSpecification> coalescedWindows = new LinkedHashMap<>();
        if (hasCounters) {
            for (CounterDefinition counter : counters) {
                if (counter != null && !counter.indexFields().isEmpty()) {
                    coalescedWindows.computeIfAbsent(counter.indexFields(), k -> new ProfilingWindowSpecification())
                        .includeSeconds(counter.windowSeconds());
                }
            }
        }
        if (hasPrecedents) {
            for (PrecedentDefinition precedent : precedents) {
                if (precedent != null && !precedent.indexFields().isEmpty()) {
                    ProfilingWindowSpecification specification = coalescedWindows.computeIfAbsent(
                        precedent.indexFields(),
                        k -> new ProfilingWindowSpecification()
                    );
                    if (precedent.maxLookbackSeconds() == null) {
                        specification.markUnbounded();
                    } else {
                        specification.includeSeconds(precedent.maxLookbackSeconds());
                    }
                }
            }
        }

        // 2. Build a single batch of IndexLookups for all resolvable entity keys
        List<List<String>> fetchedFieldGroups = new ArrayList<>(coalescedWindows.size());
        List<IndexLookup> lookups = new ArrayList<>(coalescedWindows.size());
        Set<List<String>> nullKeyGroups = new HashSet<>();

        for (Map.Entry<List<String>, ProfilingWindowSpecification> entry : coalescedWindows.entrySet()) {
            List<String> indexFields = entry.getKey();
            List<Object> indexValues = resolveIndexValues(indexFields, currentEvent);
            if (indexValues == null) {
                nullKeyGroups.add(indexFields);
                continue;
            }
            Instant fromInclusive = entry.getValue().resolveFromInclusive(eventTime);
            fetchedFieldGroups.add(indexFields);
            lookups.add(new IndexLookup(indexFields, indexValues, fromInclusive, eventTime, currentEvent.eventId()));
        }

        // 3. Single round-trip to EventStore for ALL counters and precedents
        Map<List<String>, List<EventRecord>> timelinesByIndex = new HashMap<>(lookups.size() * 2);
        if (!lookups.isEmpty()) {
            List<List<EventRecord>> batchResults = eventStore.findBatch(effectiveMandator, lookups);
            for (int i = 0; i < fetchedFieldGroups.size(); i++) {
                List<EventRecord> timeline = i < batchResults.size() && batchResults.get(i) != null
                    ? batchResults.get(i)
                    : List.of();
                timelinesByIndex.put(fetchedFieldGroups.get(i), timeline);
            }
        }

        // 4. Evaluate all counters and precedents strictly in memory from fetched timelines
        Map<String, Object> derived = new LinkedHashMap<>();

        if (hasCounters) {
            for (CounterDefinition counter : counters) {
                if (counter == null || counter.name() == null) {
                    continue;
                }
                Object value = evaluateCounterFromTimeline(
                    counter,
                    currentEvent,
                    nullKeyGroups.contains(counter.indexFields()) ? null : timelinesByIndex.getOrDefault(counter.indexFields(), List.of()),
                    evalContext
                );
                derived.put(counter.name(), value);
            }
        }

        if (hasPrecedents) {
            for (PrecedentDefinition precedent : precedents) {
                if (precedent == null || precedent.name() == null) {
                    continue;
                }
                Object value = evaluatePrecedentFromTimeline(
                    precedent,
                    currentEvent,
                    nullKeyGroups.contains(precedent.indexFields()) ? null : timelinesByIndex.getOrDefault(precedent.indexFields(), List.of()),
                    evalContext
                );
                derived.put(precedent.name(), value);
            }
        }

        return derived;
    }

    private Object evaluateCounterFromTimeline(
        CounterDefinition counter,
        EventRecord currentEvent,
        List<EventRecord> timeline,
        EvaluationContext evalContext
    ) {
        if (timeline == null) {
            return counter.aggregation() == CounterAggregation.COUNT
                || counter.aggregation() == CounterAggregation.DISTINCT_COUNT ? 0L : null;
        }

        Instant fromInclusive = currentEvent.timestamp().minusSeconds(counter.windowSeconds());
        int startIdx = lowerBound(timeline, fromInclusive);

        AggregationAccumulator accumulator = new AggregationAccumulator(counter.aggregation(), counter.valueField());
        for (int i = startIdx; i < timeline.size(); i++) {
            EventRecord candidate = timeline.get(i);
            if (matchesFilter(counter.filter(), candidate, evalContext)) {
                accumulator.accept(candidate);
            }
        }

        if (counter.includeCurrentEvent() && matchesFilter(counter.filter(), currentEvent, evalContext)) {
            accumulator.accept(currentEvent);
        }

        return accumulator.result();
    }

    private Object evaluatePrecedentFromTimeline(
        PrecedentDefinition precedent,
        EventRecord currentEvent,
        List<EventRecord> timeline,
        EvaluationContext evalContext
    ) {
        if (timeline == null || timeline.isEmpty()) {
            return precedent.operation() == PrecedentOperation.CHANGED_FROM_PREVIOUS ? false : null;
        }

        Instant earliestInclusive = precedent.maxLookbackSeconds() != null
            ? currentEvent.timestamp().minusSeconds(precedent.maxLookbackSeconds())
            : null;

        EventRecord previous = null;
        for (int i = timeline.size() - 1; i >= 0; i--) {
            EventRecord candidate = timeline.get(i);
            if (earliestInclusive != null && candidate.timestamp().isBefore(earliestInclusive)) {
                break;
            }
            if (matchesFilter(precedent.filter(), candidate, evalContext)) {
                previous = candidate;
                break;
            }
        }

        if (previous == null) {
            return precedent.operation() == PrecedentOperation.CHANGED_FROM_PREVIOUS ? false : null;
        }

        FieldPath targetPath = precedent.targetField() == null ? null : FieldPath.parse(precedent.targetField());
        return switch (precedent.operation()) {
            case PREVIOUS_VALUE -> previous.resolve(targetPath);
            case SECONDS_SINCE_PREVIOUS -> Math.max(0L, Duration.between(previous.timestamp(), currentEvent.timestamp()).getSeconds());
            case CHANGED_FROM_PREVIOUS -> {
                Object prevVal = previous.resolve(targetPath);
                Object currVal = currentEvent.resolve(targetPath);
                yield !DefaultOperators.valuesEqual(prevVal, currVal);
            }
            case GEO_DISTANCE_KILOMETERS -> {
                Object prevCoord = previous.resolve(targetPath);
                Object currCoord = currentEvent.resolve(targetPath);
                yield NetworkAndGeoOperators.distanceKm(prevCoord, currCoord);
            }
            case GEO_SPEED_KILOMETERS_PER_HOUR -> {
                Object prevCoord = previous.resolve(targetPath);
                Object currCoord = currentEvent.resolve(targetPath);
                Double distKm = NetworkAndGeoOperators.distanceKm(prevCoord, currCoord);
                if (distKm == null) {
                    yield null;
                }
                if (distKm == 0.0) {
                    yield 0.0;
                }
                long elapsedSeconds = Math.max(1L, Duration.between(previous.timestamp(), currentEvent.timestamp()).getSeconds());
                yield distKm / (elapsedSeconds / 3600.0);
            }
        };
    }

    private List<Object> resolveIndexValues(List<String> indexFields, EventRecord currentEvent) {
        if (indexFields == null || indexFields.isEmpty()) {
            return null;
        }
        List<Object> values = new ArrayList<>(indexFields.size());
        for (String field : indexFields) {
            Object resolved = currentEvent.resolve(field);
            if (resolved == null) {
                return null;
            }
            values.add(resolved);
        }
        return values;
    }

    private String resolveMandatorId(EventRecord currentEvent, EvaluationContext evalContext) {
        if (evalContext != null && evalContext.mandatorId() != null && !evalContext.mandatorId().isBlank()) {
            return evalContext.mandatorId();
        }
        return currentEvent.mandatorId();
    }

    private boolean matchesFilter(ConditionNode filter, EventRecord event, EvaluationContext evalContext) {
        if (filter == null) {
            return true;
        }
        return conditionEvaluator.matches(filter, FactContext.of(event.facts()), evalContext);
    }

    private static int lowerBound(List<EventRecord> timeline, Instant fromInclusive) {
        int low = 0;
        int high = timeline.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (timeline.get(mid).timestamp().isBefore(fromInclusive)) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }
}
