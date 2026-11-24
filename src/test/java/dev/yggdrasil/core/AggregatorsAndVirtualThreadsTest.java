package dev.yggdrasil.core;

import dev.yggdrasil.core.concurrency.VirtualExecutors;
import dev.yggdrasil.core.engine.CompiledRevision;
import dev.yggdrasil.core.engine.EvaluationOptions;
import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.RuleEngine;
import dev.yggdrasil.core.engine.TraceLevel;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.RevisionStatus;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.profiling.CounterDefinition;
import dev.yggdrasil.core.profiling.EventPage;
import dev.yggdrasil.core.profiling.EventQuery;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.profiling.EventSearchService;
import dev.yggdrasil.core.profiling.InMemoryEventStore;
import dev.yggdrasil.core.profiling.SearchAggregation;
import dev.yggdrasil.core.simulation.SimulationConfig;
import dev.yggdrasil.core.simulation.SimulationEngine;
import dev.yggdrasil.core.simulation.SimulationReport;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AggregatorsAndVirtualThreadsTest {

    @Test
    void computesMedianStddevP95FirstAndLastAcrossCountersAndHistoricalSearch() {
        InMemoryEventStore store = InMemoryEventStore.unbounded();
        RuleEngine engine = RuleEngine.builder().eventStore(store).build();

        ModelRevision revision = ModelRevision.builder("retail", "retail.stats", "Statistical Counters")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .counters(List.of(
                CounterDefinition.median("c.median", "customerId", "amount", 86_400),
                CounterDefinition.standardDeviation("c.standard_deviation", "customerId", "amount", 86_400),
                CounterDefinition.percentile95("c.percentile_95", "customerId", "amount", 86_400),
                CounterDefinition.first("c.first_merchant", "customerId", "merchant", 86_400),
                CounterDefinition.last("c.last_merchant", "customerId", "merchant", 86_400)
            ))
            .build();

        CompiledRevision compiled = engine.compile(revision);
        Instant t0 = Instant.parse("2026-12-13T10:00:00Z");

        // Amounts: [10, 20, 30, 40, 100] -> median=30, p95=100, mean=40, variance=((900+400+100+0+3600)/5)=1000, stddev≈31.622777
        List<EventRecord> events = List.of(
            EventRecord.of("s1", "retail", t0, Map.of("customerId", "C1", "merchant", "M-FIRST", "amount", 10)),
            EventRecord.of("s2", "retail", t0.plusSeconds(10), Map.of("customerId", "C1", "merchant", "M-2", "amount", 20)),
            EventRecord.of("s3", "retail", t0.plusSeconds(20), Map.of("customerId", "C1", "merchant", "M-3", "amount", 30)),
            EventRecord.of("s4", "retail", t0.plusSeconds(30), Map.of("customerId", "C1", "merchant", "M-4", "amount", 40)),
            EventRecord.of("s5", "retail", t0.plusSeconds(40), Map.of("customerId", "C1", "merchant", "M-LAST", "amount", 100))
        );

        List<EvaluationResult> results = engine.evaluateBatch(compiled, events, EvaluationOptions.defaults());
        EvaluationResult last = results.get(results.size() - 1);

        assertEquals(0, new BigDecimal("30").compareTo((BigDecimal) last.derivedAttributes().get("c.median")));
        assertEquals(0, new BigDecimal("100").compareTo((BigDecimal) last.derivedAttributes().get("c.percentile_95")));
        assertEquals(31.622777, ((BigDecimal) last.derivedAttributes().get("c.standard_deviation")).doubleValue(), 0.001);
        assertEquals("M-FIRST", last.derivedAttributes().get("c.first_merchant"));
        assertEquals("M-LAST", last.derivedAttributes().get("c.last_merchant"));

        // Verify the exact same aggregators work inline in EventSearchService
        EventSearchService searchService = new EventSearchService(store);
        EventPage page = searchService.search(EventQuery.builder("retail")
            .lastDays(1, t0.plusSeconds(60))
            .aggregate(
                SearchAggregation.median("medianAmount", "amount"),
                SearchAggregation.standardDeviation("standardDeviationAmount", "amount"),
                SearchAggregation.percentile95("percentile95Amount", "amount"),
                SearchAggregation.first("firstMerchant", "merchant"),
                SearchAggregation.last("lastMerchant", "merchant")
            )
            .build());

        assertEquals(5L, page.totalMatched());
        assertEquals(0, new BigDecimal("30").compareTo((BigDecimal) page.aggregations().get("medianAmount")));
        assertEquals(0, new BigDecimal("100").compareTo((BigDecimal) page.aggregations().get("percentile95Amount")));
        assertEquals(31.622777, ((BigDecimal) page.aggregations().get("standardDeviationAmount")).doubleValue(), 0.001);
        assertEquals("M-FIRST", page.aggregations().get("firstMerchant"));
        assertEquals("M-LAST", page.aggregations().get("lastMerchant"));
    }

    @Test
    void runsBoundedVirtualThreadsSafelyForConcurrentBatchAndMultiChallengerSimulations() {
        List<Boolean> ranOnVirtual = VirtualExecutors.runAll(
            List.of(
                () -> Thread.currentThread().isVirtual(),
                () -> Thread.currentThread().isVirtual(),
                () -> Thread.currentThread().isVirtual()
            ),
            2
        );
        assertEquals(List.of(true, true, true), ranOnVirtual);

        RuleEngine engine = new RuleEngine();
        ModelRevision champion = buildSimpleModel("v1", 1, RevisionStatus.CHAMPION, 1000);
        ModelRevision challengerA = buildSimpleModel("v2a", 2, RevisionStatus.CHALLENGER, 600);
        ModelRevision challengerB = buildSimpleModel("v2b", 3, RevisionStatus.CHALLENGER, 300);

        CompiledRevision compiled = engine.compile(champion);
        Instant t0 = Instant.parse("2026-12-13T12:00:00Z");
        List<EventRecord> batch = List.of(
            EventRecord.labeled("e1", "pix", t0, Map.of("amount", 1200), "FRAUD"),
            EventRecord.labeled("e2", "pix", t0.plusSeconds(5), Map.of("amount", 700), "FRAUD"),
            EventRecord.labeled("e3", "pix", t0.plusSeconds(10), Map.of("amount", 400), "LEGIT"),
            EventRecord.labeled("e4", "pix", t0.plusSeconds(15), Map.of("amount", 100), "LEGIT")
        );

        // Stateful recording must be rejected on concurrent unordered batch
        assertThrows(IllegalArgumentException.class, () ->
            engine.evaluateBatchConcurrent(compiled, batch, new EvaluationOptions(true, TraceLevel.NONE), 4)
        );

        // Stateless concurrent evaluation preserves exact input order
        List<EvaluationResult> concurrentResults = engine.evaluateBatchConcurrent(
            compiled, batch, new EvaluationOptions(false, TraceLevel.NONE), 2
        );
        assertEquals(List.of("e1", "e2", "e3", "e4"), concurrentResults.stream().map(EvaluationResult::eventId).toList());
        assertEquals(List.of("DECLINE", "APPROVE", "APPROVE", "APPROVE"), concurrentResults.stream().map(EvaluationResult::decision).toList());

        // Multi-challenger simulation runs Champion once + all Challengers concurrently on Virtual Threads
        SimulationEngine simulator = new SimulationEngine(engine);
        List<SimulationReport> reports = simulator.simulateChallengers(
            champion, List.of(challengerA, challengerB), batch, SimulationConfig.fraudDefaults(), engine.listProvider()
        );
        assertEquals(2, reports.size());
        assertEquals(1L, reports.get(0).changedEventCount()); // v2a changed e2
        assertEquals(2L, reports.get(1).changedEventCount()); // v2b changed e2 and e3
    }

    private ModelRevision buildSimpleModel(String id, int version, RevisionStatus status, int threshold) {
        return ModelRevision.builder("pix", "pix.rules", "PIX Rules")
            .id(id)
            .version(version)
            .status(status)
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .rules(List.of(
                Rule.builder("high-val", "High Value")
                    .priority(100)
                    .condition(ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN_OR_EQUALS, threshold))
                    .score(100)
                    .decision("DECLINE")
                    .build()
            ))
            .build();
    }
}
