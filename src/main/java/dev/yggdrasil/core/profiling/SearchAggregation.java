package dev.yggdrasil.core.profiling;

/**
 * Inline metric computed across all events matched by an {@link EventQuery} in the same
 * single-call search response (avoiding separate count/sum/average requests).
 */
public record SearchAggregation(
    String name,
    CounterAggregation function,
    String field
) {

    public static SearchAggregation count(String name) {
        return new SearchAggregation(name, CounterAggregation.COUNT, null);
    }

    public static SearchAggregation sum(String name, String field) {
        return new SearchAggregation(name, CounterAggregation.SUM, field);
    }

    public static SearchAggregation average(String name, String field) {
        return new SearchAggregation(name, CounterAggregation.AVERAGE, field);
    }

    public static SearchAggregation minimum(String name, String field) {
        return new SearchAggregation(name, CounterAggregation.MINIMUM, field);
    }

    public static SearchAggregation maximum(String name, String field) {
        return new SearchAggregation(name, CounterAggregation.MAXIMUM, field);
    }

    public static SearchAggregation distinctCount(String name, String field) {
        return new SearchAggregation(name, CounterAggregation.DISTINCT_COUNT, field);
    }

    public static SearchAggregation median(String name, String field) {
        return new SearchAggregation(name, CounterAggregation.MEDIAN, field);
    }

    public static SearchAggregation standardDeviation(String name, String field) {
        return new SearchAggregation(name, CounterAggregation.STANDARD_DEVIATION, field);
    }

    public static SearchAggregation percentile95(String name, String field) {
        return new SearchAggregation(name, CounterAggregation.PERCENTILE_95, field);
    }

    public static SearchAggregation first(String name, String field) {
        return new SearchAggregation(name, CounterAggregation.FIRST, field);
    }

    public static SearchAggregation last(String name, String field) {
        return new SearchAggregation(name, CounterAggregation.LAST, field);
    }
}
