package dev.yggdrasil.core.profiling;

import dev.yggdrasil.core.evaluator.DefaultOperators;
import dev.yggdrasil.core.resolver.FieldPath;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Shared single-pass accumulator powering both real-time {@link CounterDefinition}s
 * in {@link ProfilingEngine} and inline {@link SearchAggregation}s in {@link EventSearchService}.
 * <p>
 * Uses exact {@link BigDecimal} arithmetic for {@code SUM}/{@code AVG}/{@code MIN}/{@code MAX}/
 * {@code MEDIAN}/{@code PERCENTILE_95}, Welford's numerically stable algorithm for {@code STDDEV},
 * canonical numeric normalization for {@code DISTINCT_COUNT}, and timestamp ordering for {@code FIRST}/{@code LAST}.
 */
public final class AggregationAccumulator {

    private static final int SCALE = 6;

    private final CounterAggregation function;
    private final String rawField;
    private final FieldPath fieldPath;

    private long count = 0L;
    private BigDecimal sum = BigDecimal.ZERO;
    private long numericCount = 0L;
    private BigDecimal min = null;
    private BigDecimal max = null;

    // Welford online variance state for STDDEV
    private double welfordMean = 0.0;
    private double welfordM2 = 0.0;

    // Collected numeric values only when MEDIAN or PERCENTILE_95 is requested
    private final List<BigDecimal> samples;
    private final Set<Object> distinct;

    // Timestamp-tracked FIRST / LAST values
    private Instant firstTimestamp;
    private Object firstValue;
    private Instant lastTimestamp;
    private Object lastValue;

    public AggregationAccumulator(CounterAggregation function, String field) {
        this.function = Objects.requireNonNull(function, "function must not be null");
        this.rawField = field;
        this.fieldPath = (field == null || field.isBlank()) ? null : FieldPath.parse(field);
        this.samples = (function == CounterAggregation.MEDIAN || function == CounterAggregation.PERCENTILE_95)
            ? new ArrayList<>()
            : null;
        this.distinct = (function == CounterAggregation.DISTINCT_COUNT)
            ? new LinkedHashSet<>()
            : null;
    }

    public void accept(EventRecord event) {
        if (event == null) {
            return;
        }
        count++;

        switch (function) {
            case COUNT -> { }
            case DISTINCT_COUNT -> {
                Object val = resolve(event);
                if (val != null) {
                    distinct.add(DefaultOperators.canonicalKey(val));
                }
            }
            case SUM, AVERAGE, MINIMUM, MAXIMUM -> {
                BigDecimal bd = resolveNumeric(event);
                if (bd != null) {
                    sum = sum.add(bd);
                    numericCount++;
                    if (min == null || bd.compareTo(min) < 0) {
                        min = bd;
                    }
                    if (max == null || bd.compareTo(max) > 0) {
                        max = bd;
                    }
                }
            }
            case STANDARD_DEVIATION -> {
                BigDecimal bd = resolveNumeric(event);
                if (bd != null) {
                    numericCount++;
                    double x = bd.doubleValue();
                    double delta = x - welfordMean;
                    welfordMean += delta / numericCount;
                    double delta2 = x - welfordMean;
                    welfordM2 += delta * delta2;
                }
            }
            case MEDIAN, PERCENTILE_95 -> {
                BigDecimal bd = resolveNumeric(event);
                if (bd != null) {
                    samples.add(bd);
                }
            }
            case FIRST -> {
                Object val = resolve(event);
                if (val != null && (firstTimestamp == null || event.timestamp().isBefore(firstTimestamp))) {
                    firstTimestamp = event.timestamp();
                    firstValue = val;
                }
            }
            case LAST -> {
                Object val = resolve(event);
                if (val != null && (lastTimestamp == null || !event.timestamp().isBefore(lastTimestamp))) {
                    lastTimestamp = event.timestamp();
                    lastValue = val;
                }
            }
        }
    }

    public Object result() {
        return switch (function) {
            case COUNT -> count;
            case DISTINCT_COUNT -> (long) distinct.size();
            case SUM -> sum;
            case AVERAGE -> numericCount == 0
                ? null
                : normalize(sum.divide(BigDecimal.valueOf(numericCount), SCALE, RoundingMode.HALF_UP));
            case MINIMUM -> min;
            case MAXIMUM -> max;
            case STANDARD_DEVIATION -> {
                if (numericCount == 0) {
                    yield null;
                }
                double variance = welfordM2 / numericCount;
                double standardDeviation = Math.sqrt(Math.max(0.0, variance));
                yield normalize(BigDecimal.valueOf(standardDeviation).setScale(SCALE, RoundingMode.HALF_UP));
            }
            case MEDIAN -> computeMedian();
            case PERCENTILE_95 -> computePercentile(0.95);
            case FIRST -> firstValue;
            case LAST -> lastValue;
        };
    }

    private BigDecimal computeMedian() {
        if (samples == null || samples.isEmpty()) {
            return null;
        }
        Collections.sort(samples);
        int size = samples.size();
        int mid = size / 2;
        if (size % 2 == 1) {
            return normalize(samples.get(mid));
        }
        BigDecimal avg = samples.get(mid - 1)
            .add(samples.get(mid))
            .divide(BigDecimal.valueOf(2), SCALE, RoundingMode.HALF_UP);
        return normalize(avg);
    }

    private BigDecimal computePercentile(double percentile) {
        if (samples == null || samples.isEmpty()) {
            return null;
        }
        Collections.sort(samples);
        int rank = (int) Math.ceil(percentile * samples.size());
        int index = Math.max(0, Math.min(samples.size() - 1, rank - 1));
        return normalize(samples.get(index));
    }

    private BigDecimal resolveNumeric(EventRecord event) {
        Object val = resolve(event);
        if (val instanceof Number number) {
            return DefaultOperators.toBigDecimal(number);
        }
        return null;
    }

    private Object resolve(EventRecord event) {
        if (rawField == null) {
            return null;
        }
        if ("_actualLabel".equals(rawField)) {
            return event.actualLabel();
        }
        if ("_mandatorId".equals(rawField)) {
            return event.mandatorId();
        }
        if ("_eventId".equals(rawField)) {
            return event.eventId();
        }
        if ("_timestamp".equals(rawField)) {
            return event.timestamp();
        }
        return event.resolve(fieldPath);
    }

    private static BigDecimal normalize(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.compareTo(BigDecimal.ZERO) == 0 ? BigDecimal.ZERO : stripped;
    }
}
