package dev.yggdrasil.core.profiling;

/**
 * Per-query state pairing a {@link SearchAggregation} definition with its streaming
 * {@link AggregationAccumulator}.
 */
final class SearchAggregationState {

    private final SearchAggregation definition;
    private final AggregationAccumulator accumulator;

    SearchAggregationState(SearchAggregation definition) {
        this.definition = definition;
        this.accumulator = new AggregationAccumulator(definition.function(), definition.field());
    }

    String name() {
        return definition.name();
    }

    void accept(EventRecord event) {
        accumulator.accept(event);
    }

    Object finish() {
        return accumulator.result();
    }
}
