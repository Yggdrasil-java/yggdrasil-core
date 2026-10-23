package dev.yggdrasil.core.profiling;

import dev.yggdrasil.core.model.ConditionNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Velocity / behavioral profiling counter (equivalent to Counters in IBM Safer Payments).
 * Computes an aggregate over recent events sharing the same single or composite {@code indexFields}
 * (e.g. {@code ["card.id"]} or {@code ["card.id", "merchant.id"]}) within a rolling
 * {@code windowSeconds} window, exposing the result as a derived fact named {@code name}.
 */
public record CounterDefinition(
    String name,
    String description,
    List<String> indexFields,
    String valueField,
    CounterAggregation aggregation,
    long windowSeconds,
    boolean includeCurrentEvent,
    ConditionNode filter
) {

    public CounterDefinition {
        indexFields = indexFields == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(indexFields));
    }

    public static CounterDefinition count(String name, String indexField, long windowSeconds) {
        return count(name, List.of(indexField), windowSeconds);
    }

    public static CounterDefinition count(String name, List<String> indexFields, long windowSeconds) {
        return new CounterDefinition(name, null, indexFields, null, CounterAggregation.COUNT, windowSeconds, true, null);
    }

    public static CounterDefinition sum(String name, String indexField, String valueField, long windowSeconds) {
        return sum(name, List.of(indexField), valueField, windowSeconds);
    }

    public static CounterDefinition sum(String name, List<String> indexFields, String valueField, long windowSeconds) {
        return new CounterDefinition(name, null, indexFields, valueField, CounterAggregation.SUM, windowSeconds, true, null);
    }

    public static CounterDefinition distinctCount(String name, String indexField, String valueField, long windowSeconds) {
        return distinctCount(name, List.of(indexField), valueField, windowSeconds);
    }

    public static CounterDefinition distinctCount(String name, List<String> indexFields, String valueField, long windowSeconds) {
        return new CounterDefinition(name, null, indexFields, valueField, CounterAggregation.DISTINCT_COUNT, windowSeconds, true, null);
    }

    public static CounterDefinition average(String name, String indexField, String valueField, long windowSeconds) {
        return new CounterDefinition(name, null, List.of(indexField), valueField, CounterAggregation.AVERAGE, windowSeconds, true, null);
    }

    public static CounterDefinition minimum(String name, String indexField, String valueField, long windowSeconds) {
        return new CounterDefinition(name, null, List.of(indexField), valueField, CounterAggregation.MINIMUM, windowSeconds, true, null);
    }

    public static CounterDefinition maximum(String name, String indexField, String valueField, long windowSeconds) {
        return new CounterDefinition(name, null, List.of(indexField), valueField, CounterAggregation.MAXIMUM, windowSeconds, true, null);
    }

    public static CounterDefinition median(String name, String indexField, String valueField, long windowSeconds) {
        return new CounterDefinition(name, null, List.of(indexField), valueField, CounterAggregation.MEDIAN, windowSeconds, true, null);
    }

    public static CounterDefinition standardDeviation(String name, String indexField, String valueField, long windowSeconds) {
        return new CounterDefinition(name, null, List.of(indexField), valueField, CounterAggregation.STANDARD_DEVIATION, windowSeconds, true, null);
    }

    public static CounterDefinition percentile95(String name, String indexField, String valueField, long windowSeconds) {
        return new CounterDefinition(name, null, List.of(indexField), valueField, CounterAggregation.PERCENTILE_95, windowSeconds, true, null);
    }

    public static CounterDefinition first(String name, String indexField, String valueField, long windowSeconds) {
        return new CounterDefinition(name, null, List.of(indexField), valueField, CounterAggregation.FIRST, windowSeconds, true, null);
    }

    public static CounterDefinition last(String name, String indexField, String valueField, long windowSeconds) {
        return new CounterDefinition(name, null, List.of(indexField), valueField, CounterAggregation.LAST, windowSeconds, true, null);
    }

    /**
     * Creates a filtered {@code COUNT} counter over a {@link Duration} window
     * (e.g. purchases above 3000 in the last 90 days).
     */
    public static CounterDefinition filteredCount(
        String name,
        String indexField,
        Duration window,
        boolean includeCurrentEvent,
        ConditionNode filter
    ) {
        return new CounterDefinition(
            name, null, List.of(indexField), null,
            CounterAggregation.COUNT, window.toSeconds(), includeCurrentEvent, filter
        );
    }

    /**
     * Creates a filtered {@code SUM} counter over a {@link Duration} window.
     */
    public static CounterDefinition filteredSum(
        String name,
        String indexField,
        String valueField,
        Duration window,
        boolean includeCurrentEvent,
        ConditionNode filter
    ) {
        return new CounterDefinition(
            name, null, List.of(indexField), valueField,
            CounterAggregation.SUM, window.toSeconds(), includeCurrentEvent, filter
        );
    }
}
