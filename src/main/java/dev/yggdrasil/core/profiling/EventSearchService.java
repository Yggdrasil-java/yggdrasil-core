package dev.yggdrasil.core.profiling;

import dev.yggdrasil.core.evaluator.ConditionEvaluator;
import dev.yggdrasil.core.evaluator.EvaluationContext;
import dev.yggdrasil.core.evaluator.OperatorRegistry;
import dev.yggdrasil.core.masterdata.ListProvider;
import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.ConditionNode;
import dev.yggdrasil.core.model.LogicalOperator;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.resolver.FactContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Executes declarative historical searches ({@link EventQuery}) over an {@link EventStore}
 * in a single call, automatically leveraging materialized entity indexes when top-level
 * equality predicates match an index, and computing inline {@link SearchAggregation}s and
 * facet counts in a single pass.
 */
public final class EventSearchService {

    private final EventStore eventStore;
    private final ListProvider listProvider;
    private final ConditionEvaluator conditionEvaluator;

    public EventSearchService(EventStore eventStore) {
        this(eventStore, ListProvider.empty(), OperatorRegistry.withDefaults());
    }

    public EventSearchService(EventStore eventStore, ListProvider listProvider, OperatorRegistry operatorRegistry) {
        this.eventStore = Objects.requireNonNull(eventStore, "eventStore must not be null");
        this.listProvider = listProvider == null ? ListProvider.empty() : listProvider;
        this.conditionEvaluator = new ConditionEvaluator(
            Objects.requireNonNull(operatorRegistry, "operatorRegistry must not be null")
        );
    }

    public EventPage search(EventQuery query) {
        Objects.requireNonNull(query, "query must not be null");

        List<EventRecord> candidates = fetchCandidates(query);

        List<SearchAggregationState> aggStates = buildAggregationStates(query.aggregations());
        List<SearchFacetState> facetStates = buildFacetStates(query.facetFields());

        List<EventRecord> matched = new ArrayList<>();
        for (EventRecord event : candidates) {
            if (query.actualLabel() != null && !query.actualLabel().isBlank()) {
                if (!query.actualLabel().equalsIgnoreCase(event.actualLabel())) {
                    continue;
                }
            }
            if (query.filter() != null && !matchesFilter(query, event)) {
                continue;
            }
            matched.add(event);

            for (SearchAggregationState state : aggStates) {
                state.accept(event);
            }
            for (SearchFacetState facet : facetStates) {
                facet.accept(event);
            }
        }

        Comparator<EventRecord> comparator = Comparator.comparing(EventRecord::timestamp);
        if (query.sortDirection() == SortDirection.DESCENDING) {
            comparator = comparator.reversed();
        }
        matched.sort(comparator);

        long totalMatched = matched.size();
        int fromIndex = Math.min(query.offset(), matched.size());
        int toIndex = Math.min(fromIndex + query.limit(), matched.size());
        List<EventRecord> pageItems = matched.subList(fromIndex, toIndex);

        Map<String, Object> aggResults = new LinkedHashMap<>(aggStates.size());
        for (SearchAggregationState state : aggStates) {
            aggResults.put(state.name(), state.finish());
        }

        Map<String, Map<String, Long>> facetResults = new LinkedHashMap<>(facetStates.size());
        for (SearchFacetState facet : facetStates) {
            facetResults.put(facet.fieldName(), facet.counts());
        }

        return new EventPage(pageItems, totalMatched, query.offset(), query.limit(), aggResults, facetResults);
    }

    /**
     * Pushes top-level AND equality constraints down to a materialized {@link EventStore} index
     * whenever available (O(1) entity lookup instead of scanning the full mandator range).
     */
    private List<EventRecord> fetchCandidates(EventQuery query) {
        if (query.filter() != null) {
            Map<String, Object> eqConstraints = new LinkedHashMap<>();
            collectTopLevelEquals(query.filter(), eqConstraints);

            for (Map.Entry<String, Object> entry : eqConstraints.entrySet()) {
                List<String> singleField = List.of(entry.getKey());
                if (eventStore.hasIndex(query.mandatorId(), singleField)) {
                    return eventStore.findWindow(
                        query.mandatorId(),
                        singleField,
                        List.of(entry.getValue()),
                        query.fromInclusive(),
                        query.toInclusive(),
                        null
                    );
                }
            }
        }

        return eventStore.findByTimeRange(
            query.mandatorId(),
            query.fromInclusive(),
            query.toInclusive()
        );
    }

    private void collectTopLevelEquals(ConditionNode node, Map<String, Object> out) {
        if (node instanceof ConditionLeaf leaf) {
            if (leaf.operator() == ComparisonOperator.EQUALS
                && !leaf.usesFieldReference()
                && leaf.field() != null
                && !leaf.field().isBlank()
                && leaf.value() != null) {
                out.putIfAbsent(leaf.field(), leaf.value());
            }
        } else if (node instanceof ConditionGroup group && group.operator() == LogicalOperator.AND) {
            for (ConditionNode child : group.children()) {
                collectTopLevelEquals(child, out);
            }
        }
    }

    private boolean matchesFilter(EventQuery query, EventRecord event) {
        String mandatorId = (event.mandatorId() != null && !event.mandatorId().isBlank())
            ? event.mandatorId()
            : query.mandatorId();
        EvaluationContext evalContext = new EvaluationContext(mandatorId, listProvider, event.timestamp());

        Map<String, Object> metadata = new LinkedHashMap<>(4);
        metadata.put("_eventId", event.eventId());
        metadata.put("_mandatorId", mandatorId);
        metadata.put("_timestamp", event.timestamp());
        metadata.put("_actualLabel", event.actualLabel());

        FactContext facts = FactContext.of(event.facts()).withOverlay(metadata);
        return conditionEvaluator.matches(query.filter(), facts, evalContext);
    }

    private List<SearchAggregationState> buildAggregationStates(List<SearchAggregation> definitions) {
        if (definitions == null || definitions.isEmpty()) {
            return List.of();
        }
        List<SearchAggregationState> states = new ArrayList<>(definitions.size());
        for (SearchAggregation def : definitions) {
            if (def != null && def.name() != null && !def.name().isBlank() && def.function() != null) {
                states.add(new SearchAggregationState(def));
            }
        }
        return states;
    }

    private List<SearchFacetState> buildFacetStates(List<String> facetFields) {
        if (facetFields == null || facetFields.isEmpty()) {
            return List.of();
        }
        List<SearchFacetState> states = new ArrayList<>(facetFields.size());
        for (String field : facetFields) {
            if (field != null && !field.isBlank()) {
                states.add(new SearchFacetState(field));
            }
        }
        return states;
    }
}
