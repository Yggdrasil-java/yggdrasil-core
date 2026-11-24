package dev.yggdrasil.core;

import dev.yggdrasil.core.engine.CompiledRevision;
import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.RuleEngine;
import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.profiling.CounterDefinition;
import dev.yggdrasil.core.profiling.EventPage;
import dev.yggdrasil.core.profiling.EventQuery;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.profiling.EventSearchService;
import dev.yggdrasil.core.profiling.EventStore;
import dev.yggdrasil.core.profiling.InMemoryEventStore;
import dev.yggdrasil.core.profiling.IndexLookup;
import dev.yggdrasil.core.profiling.PrecedentDefinition;
import dev.yggdrasil.core.profiling.SearchAggregation;
import dev.yggdrasil.core.profiling.SortDirection;
import dev.yggdrasil.core.serialization.ModelSerializer;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventSearchServiceTest {

    @Test
    void searchesPurchasesAbove3000InLast3MonthsWithPaginationAndSorting() {
        InMemoryEventStore store = InMemoryEventStore.unbounded();
        Instant now = Instant.parse("2026-12-13T18:00:00Z");

        // 4 months ago -> outside 3-month window
        store.record(EventRecord.of("tx-old", "retail", Instant.parse("2026-08-01T10:00:00Z"), Map.of(
            "type", "PURCHASE", "amount", 5000, "customerId", "C1"
        )));
        // 2 months ago, purchase <= 3000 -> filtered out by amount
        store.record(EventRecord.of("tx-small", "retail", Instant.parse("2026-10-15T10:00:00Z"), Map.of(
            "type", "PURCHASE", "amount", 2500, "customerId", "C1"
        )));
        // 2 months ago, REFUND > 3000 -> filtered out by type
        store.record(EventRecord.of("tx-refund", "retail", Instant.parse("2026-10-20T10:00:00Z"), Map.of(
            "type", "REFUND", "amount", 4500, "customerId", "C1"
        )));
        // Matching purchases inside last 3 months (> 3000)
        store.record(EventRecord.of("tx-match-1", "retail", Instant.parse("2026-10-01T12:00:00Z"), Map.of(
            "type", "PURCHASE", "amount", 3200, "customerId", "C1"
        )));
        store.record(EventRecord.of("tx-match-2", "retail", Instant.parse("2026-11-10T15:00:00Z"), Map.of(
            "type", "PURCHASE", "amount", 4800, "customerId", "C2"
        )));
        store.record(EventRecord.of("tx-match-3", "retail", Instant.parse("2026-12-10T09:00:00Z"), Map.of(
            "type", "PURCHASE", "amount", 9100, "customerId", "C1"
        )));
        // Different mandator -> isolated
        store.record(EventRecord.of("tx-other", "other-app", Instant.parse("2026-12-11T09:00:00Z"), Map.of(
            "type", "PURCHASE", "amount", 9999, "customerId", "C1"
        )));

        EventSearchService searchService = new EventSearchService(store);

        EventQuery query = EventQuery.builder("retail")
            .lastMonths(3, now)
            .filter(ConditionGroup.and(
                ConditionLeaf.of("type", ComparisonOperator.EQUALS, "PURCHASE"),
                ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN, 3000)
            ))
            .aggregate(
                SearchAggregation.sum("totalAmount", "amount"),
                SearchAggregation.maximum("maxAmount", "amount"),
                SearchAggregation.distinctCount("uniqueCustomers", "customerId")
            )
            .facetBy("customerId")
            .sortDirection(SortDirection.DESCENDING)
            .offset(0)
            .limit(2)
            .build();

        // JSON round-trip of EventQuery works cleanly for REST API / Angular
        ModelSerializer serializer = new ModelSerializer();
        EventQuery restoredQuery = serializer.queryFromJson(serializer.toJson(query));
        assertEquals(query, restoredQuery);

        EventPage page1 = searchService.search(restoredQuery);
        assertEquals(3L, page1.totalMatched());
        assertEquals(2, page1.items().size());
        assertTrue(page1.hasMore());
        assertEquals("tx-match-3", page1.items().get(0).eventId());
        assertEquals("tx-match-2", page1.items().get(1).eventId());
        // Single-call inline aggregations & facets across ALL 3 matched events (3200 + 4800 + 9100 = 17100)
        assertEquals(0, new BigDecimal("17100").compareTo((BigDecimal) page1.aggregations().get("totalAmount")));
        assertEquals(0, new BigDecimal("9100").compareTo((BigDecimal) page1.aggregations().get("maxAmount")));
        assertEquals(2L, page1.aggregations().get("uniqueCustomers"));
        assertEquals(2L, page1.facets().get("customerId").get("C1"));
        assertEquals(1L, page1.facets().get("customerId").get("C2"));

        EventPage page2 = searchService.search(EventQuery.builder("retail")
            .lastMonths(3, now)
            .filter(query.filter())
            .sortDirection(SortDirection.DESCENDING)
            .offset(2)
            .limit(2)
            .build());
        assertEquals(3L, page2.totalMatched());
        assertEquals(1, page2.items().size());
        assertFalse(page2.hasMore());
        assertEquals("tx-match-1", page2.items().get(0).eventId());
    }

    @Test
    void evaluatesRuleUsingFiltered3MonthPurchaseHistoryCounter() {
        InMemoryEventStore store = InMemoryEventStore.unbounded();
        RuleEngine engine = RuleEngine.builder().eventStore(store).build();

        ModelRevision revision = ModelRevision.builder("retail", "retail.history", "3-Month High Value History")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .counters(List.of(
                CounterDefinition.filteredCount(
                    "counter.high_value_purchases_90d",
                    "customerId",
                    Duration.ofDays(90),
                    true,
                    ConditionGroup.and(
                        ConditionLeaf.of("type", ComparisonOperator.EQUALS, "PURCHASE"),
                        ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN, 3000)
                    )
                )
            ))
            .rules(List.of(
                Rule.builder("frequent-high-value", "2+ High Value Purchases in 90 Days")
                    .priority(100)
                    .condition(ConditionLeaf.of("counter.high_value_purchases_90d", ComparisonOperator.GREATER_THAN_OR_EQUALS, 2))
                    .score(60)
                    .decision("REVIEW")
                    .reasonCodes("FREQUENT_HIGH_VALUE_90D")
                    .build()
            ))
            .build();

        CompiledRevision compiled = engine.compile(revision);

        // 1st purchase > 3000 (60 days ago) -> count = 1 -> APPROVE
        EvaluationResult r1 = engine.evaluate(compiled, EventRecord.of(
            "p1", "retail", Instant.parse("2026-10-15T10:00:00Z"),
            Map.of("customerId", "C1", "type", "PURCHASE", "amount", 3500)
        ));
        assertEquals("APPROVE", r1.decision());
        assertEquals(1L, r1.derivedAttributes().get("counter.high_value_purchases_90d"));

        // Small purchase (30 days ago) -> ignored by counter filter -> count remains 1
        EvaluationResult r2 = engine.evaluate(compiled, EventRecord.of(
            "p2", "retail", Instant.parse("2026-11-15T10:00:00Z"),
            Map.of("customerId", "C1", "type", "PURCHASE", "amount", 500)
        ));
        assertEquals("APPROVE", r2.decision());
        assertEquals(1L, r2.derivedAttributes().get("counter.high_value_purchases_90d"));

        // 2nd purchase > 3000 (today) -> count = 2 -> REVIEW!
        EvaluationResult r3 = engine.evaluate(compiled, EventRecord.of(
            "p3", "retail", Instant.parse("2026-12-13T10:00:00Z"),
            Map.of("customerId", "C1", "type", "PURCHASE", "amount", 4200)
        ));
        assertEquals("REVIEW", r3.decision());
        assertEquals(2L, r3.derivedAttributes().get("counter.high_value_purchases_90d"));
        assertTrue(r3.reasonCodes().contains("FREQUENT_HIGH_VALUE_90D"));
    }

    @Test
    void coalescesMultipleCountersAndPrecedentsIntoSingleBatchStoreCallAndPushesDownSearchIndex() {
        InMemoryEventStore delegate = InMemoryEventStore.unbounded();
        AtomicInteger batchCalls = new AtomicInteger();
        AtomicInteger windowCalls = new AtomicInteger();
        AtomicInteger timeRangeCalls = new AtomicInteger();

        EventStore spyStore = new EventStore() {
            @Override
            public void record(EventRecord event) {
                delegate.record(event);
            }

            @Override
            public void registerIndex(String mandatorId, List<String> indexFields) {
                delegate.registerIndex(mandatorId, indexFields);
            }

            @Override
            public boolean hasIndex(String mandatorId, List<String> indexFields) {
                return delegate.hasIndex(mandatorId, indexFields);
            }

            @Override
            public List<List<EventRecord>> findBatch(String mandatorId, List<IndexLookup> lookups) {
                batchCalls.incrementAndGet();
                return delegate.findBatch(mandatorId, lookups);
            }

            @Override
            public List<EventRecord> findByTimeRange(String mandatorId, Instant fromInclusive, Instant toInclusive) {
                timeRangeCalls.incrementAndGet();
                return delegate.findByTimeRange(mandatorId, fromInclusive, toInclusive);
            }

            @Override
            public List<EventRecord> findWindow(
                String mandatorId, List<String> indexFields, List<Object> indexValues,
                Instant fromInclusive, Instant toInclusive, String excludeEventId
            ) {
                windowCalls.incrementAndGet();
                return delegate.findWindow(mandatorId, indexFields, indexValues, fromInclusive, toInclusive, excludeEventId);
            }

            @Override
            public Optional<EventRecord> findLatest(
                String mandatorId, List<String> indexFields, List<Object> indexValues,
                Instant earliestInclusive, Instant beforeOrAt, String excludeEventId
            ) {
                return delegate.findLatest(mandatorId, indexFields, indexValues, earliestInclusive, beforeOrAt, excludeEventId);
            }
        };

        RuleEngine engine = RuleEngine.builder().eventStore(spyStore).build();

        ModelRevision revision = ModelRevision.builder("retail", "retail.coalesce", "Coalesced Profiling")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .counters(List.of(
                CounterDefinition.count("c.10m", "customerId", 600),
                CounterDefinition.sum("c.1h", "customerId", "amount", 3600),
                CounterDefinition.filteredCount(
                    "c.90d_high", "customerId", Duration.ofDays(90), true,
                    ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN, 3000)
                ),
                CounterDefinition.count("c.cust_merch", List.of("customerId", "merchantId"), 1800)
            ))
            .precedents(List.of(
                PrecedentDefinition.previousValue("p.prev_merch", "customerId", "merchantId"),
                PrecedentDefinition.secondsSincePrevious("p.gap", "customerId")
            ))
            .build();

        CompiledRevision compiled = engine.compile(revision);
        Instant t0 = Instant.parse("2026-12-13T10:00:00Z");

        engine.evaluateBatch(compiled, List.of(
            EventRecord.of("b1", "retail", t0, Map.of("customerId", "C1", "merchantId", "M1", "amount", 4000)),
            EventRecord.of("b2", "retail", t0.plusSeconds(120), Map.of("customerId", "C1", "merchantId", "M2", "amount", 5000))
        ), dev.yggdrasil.core.engine.EvaluationOptions.highThroughput());

        // 2 events * 1 single batch call each (for 4 counters + 2 precedents across 2 indexes) = exactly 2 calls total!
        assertEquals(2, batchCalls.get());
        assertEquals(0, windowCalls.get());

        // Searching with customerId == "C1" pushes down to the materialized index (findWindow), avoiding full scan!
        EventSearchService searchService = new EventSearchService(spyStore);
        EventPage page = searchService.search(EventQuery.builder("retail")
            .lastMonths(3, t0.plusSeconds(300))
            .filter(ConditionGroup.and(
                ConditionLeaf.of("customerId", ComparisonOperator.EQUALS, "C1"),
                ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN, 3000)
            ))
            .build());

        assertEquals(2L, page.totalMatched());
        assertEquals(1, windowCalls.get());
        assertEquals(0, timeRangeCalls.get());
    }
}
