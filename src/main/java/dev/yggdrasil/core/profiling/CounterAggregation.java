package dev.yggdrasil.core.profiling;

/**
 * Aggregation function computed by a {@link CounterDefinition} over a sliding time window
 * or by a {@link SearchAggregation} during historical search.
 */
public enum CounterAggregation {
    COUNT,
    SUM,
    AVERAGE,
    MINIMUM,
    MAXIMUM,
    MEDIAN,
    STANDARD_DEVIATION,
    PERCENTILE_95,
    DISTINCT_COUNT,
    FIRST,
    LAST;

    public boolean requiresValueField() {
        return this != COUNT;
    }
}
