package dev.yggdrasil.core;

import dev.yggdrasil.core.engine.CompiledRevision;
import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.RuleEngine;
import dev.yggdrasil.core.masterdata.InMemoryListProvider;
import dev.yggdrasil.core.masterdata.ReferenceList;
import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.FinalRule;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.profiling.CounterDefinition;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.profiling.InMemoryEventStore;
import dev.yggdrasil.core.profiling.PrecedentDefinition;
import dev.yggdrasil.core.profiling.RetentionPolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfilingAndListsTest {

    @Test
    void detectsVelocityImpossibleTravelAndWatchlistHits() {
        InMemoryListProvider lists = new InMemoryListProvider()
            .register(ReferenceList.of("cards", "blocked_devices", "DEV-BAD-1"));

        RuleEngine engine = RuleEngine.builder()
            .listProvider(lists)
            .eventStore(InMemoryEventStore.unbounded())
            .build();

        ModelRevision revision = ModelRevision.builder("cards", "cards.fraud", "Card Fraud Detection")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .counters(List.of(
                CounterDefinition.count("counter.tx_count_10m", "card.id", 600),
                CounterDefinition.sum("counter.tx_sum_1h", "card.id", "amount", 3600)
            ))
            .precedents(List.of(
                PrecedentDefinition.previousValue("precedent.prev_country", "card.id", "country"),
                PrecedentDefinition.secondsSincePrevious("precedent.secs_since_last", "card.id"),
                PrecedentDefinition.changedFromPrevious("precedent.country_changed", "card.id", "country")
            ))
            .rules(List.of(
                Rule.builder("velocity-burst", "Card Velocity Burst")
                    .priority(100)
                    .condition(ConditionLeaf.of("counter.tx_count_10m", ComparisonOperator.GREATER_THAN_OR_EQUALS, 3))
                    .score(40)
                    .reasonCodes("VELOCITY_BURST")
                    .build(),
                Rule.builder("impossible-travel", "Impossible Travel")
                    .priority(90)
                    .condition(ConditionGroup.and(
                        ConditionLeaf.of("precedent.country_changed", ComparisonOperator.EQUALS, true),
                        ConditionLeaf.of("precedent.secs_since_last", ComparisonOperator.LESS_THAN, 300),
                        ConditionLeaf.comparingField("country", ComparisonOperator.NOT_EQUALS, "precedent.prev_country")
                    ))
                    .score(55)
                    .reasonCodes("IMPOSSIBLE_TRAVEL")
                    .build(),
                Rule.builder("blocked-device", "Blocked Device Watchlist")
                    .priority(80)
                    .condition(ConditionLeaf.inList("device.id", "blocked_devices"))
                    .score(100)
                    .decision("DECLINE")
                    .reasonCodes("BLOCKED_DEVICE")
                    .build()
            ))
            .finalRules(List.of(
                FinalRule.builder("decline-score", "Decline on score >= 80")
                    .priority(100)
                    .condition(ConditionLeaf.of("_score", ComparisonOperator.GREATER_THAN_OR_EQUALS, 80))
                    .decision("DECLINE")
                    .build()
            ))
            .build();

        CompiledRevision compiled = engine.compile(revision);
        Instant t0 = Instant.parse("2026-12-13T10:00:00Z");

        EvaluationResult r1 = engine.evaluate(compiled, EventRecord.of("e1", "cards", t0, Map.of(
            "card", Map.of("id", "CARD-1"),
            "device", Map.of("id", "DEV-OK"),
            "country", "BR",
            "amount", 100
        )));
        assertEquals("APPROVE", r1.decision());
        assertEquals(1L, r1.derivedAttributes().get("counter.tx_count_10m"));
        assertEquals(false, r1.derivedAttributes().get("precedent.country_changed"));

        EvaluationResult r2 = engine.evaluate(compiled, EventRecord.of("e2", "cards", t0.plusSeconds(60), Map.of(
            "card", Map.of("id", "CARD-1"),
            "device", Map.of("id", "DEV-OK"),
            "country", "BR",
            "amount", 200
        )));
        assertEquals("APPROVE", r2.decision());
        assertEquals(2L, r2.derivedAttributes().get("counter.tx_count_10m"));
        assertEquals(60L, r2.derivedAttributes().get("precedent.secs_since_last"));

        EvaluationResult r3 = engine.evaluate(compiled, EventRecord.of("e3", "cards", t0.plusSeconds(180), Map.of(
            "card", Map.of("id", "CARD-1"),
            "device", Map.of("id", "DEV-OK"),
            "country", "JP",
            "amount", 500
        )));
        assertEquals("DECLINE", r3.decision());
        assertEquals(95.0, r3.score());
        assertEquals(3L, r3.derivedAttributes().get("counter.tx_count_10m"));
        assertEquals(0, new BigDecimal("800").compareTo((BigDecimal) r3.derivedAttributes().get("counter.tx_sum_1h")));
        assertEquals("BR", r3.derivedAttributes().get("precedent.prev_country"));
        assertEquals(120L, r3.derivedAttributes().get("precedent.secs_since_last"));
        assertTrue(r3.reasonCodes().containsAll(List.of("VELOCITY_BURST", "IMPOSSIBLE_TRAVEL")));

        EvaluationResult r4 = engine.evaluate(compiled, EventRecord.of("e4", "cards", t0.plusSeconds(200), Map.of(
            "card", Map.of("id", "CARD-2"),
            "device", Map.of("id", "DEV-BAD-1"),
            "country", "BR",
            "amount", 10
        )));
        assertEquals("DECLINE", r4.decision());
        assertTrue(r4.reasonCodes().contains("BLOCKED_DEVICE"));
    }

    @Test
    void supportsCompositeIndexesDistinctNumericNormalizationAndMandatorFallback() {
        InMemoryEventStore store = InMemoryEventStore.unbounded();
        RuleEngine engine = RuleEngine.builder().eventStore(store).build();

        ModelRevision revision = ModelRevision.builder("pix", "pix.composite", "Composite Index Model")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .counters(List.of(
                CounterDefinition.count("counter.card_merchant_30m", List.of("card.id", "merchant.id"), 1800),
                CounterDefinition.distinctCount("counter.distinct_amounts", "card.id", "amount", 1800)
            ))
            .precedents(List.of(
                PrecedentDefinition.secondsSincePrevious("precedent.card_merchant_gap", List.of("card.id", "merchant.id"))
            ))
            .build();

        CompiledRevision compiled = engine.compile(revision);
        Instant t0 = Instant.parse("2026-12-13T11:00:00Z");

        // Event with null mandatorId must consistently fall back to revision.mandatorId ("pix")
        EvaluationResult e1 = engine.evaluate(compiled, EventRecord.of("e1", null, t0, Map.of(
            "card", Map.of("id", "C1"),
            "merchant", Map.of("id", "M1"),
            "amount", 10
        )));
        assertEquals("pix", e1.mandatorId());
        assertEquals(1L, e1.derivedAttributes().get("counter.card_merchant_30m"));
        assertEquals(1L, e1.derivedAttributes().get("counter.distinct_amounts"));

        // Different merchant M2 -> composite counter for (C1, M2) is 1; amount 10.0 equals 10 -> distinct stays 1!
        EvaluationResult e2 = engine.evaluate(compiled, EventRecord.of("e2", null, t0.plusSeconds(30), Map.of(
            "card", Map.of("id", "C1"),
            "merchant", Map.of("id", "M2"),
            "amount", 10.0
        )));
        assertEquals(1L, e2.derivedAttributes().get("counter.card_merchant_30m"));
        assertEquals(1L, e2.derivedAttributes().get("counter.distinct_amounts"));

        // Same merchant M1 again -> composite counter for (C1, M1) is 2, gap is 90s; amount 10.00 still equals 10!
        EvaluationResult e3 = engine.evaluate(compiled, EventRecord.of("e3", null, t0.plusSeconds(90), Map.of(
            "card", Map.of("id", "C1"),
            "merchant", Map.of("id", "M1"),
            "amount", new BigDecimal("10.00")
        )));
        assertEquals(2L, e3.derivedAttributes().get("counter.card_merchant_30m"));
        assertEquals(90L, e3.derivedAttributes().get("precedent.card_merchant_gap"));
        assertEquals(1L, e3.derivedAttributes().get("counter.distinct_amounts"));
    }

    @Test
    void computesGeoDistanceAndImpossibleTravelSpeedInPrecedents() {
        RuleEngine engine = RuleEngine.builder().eventStore(InMemoryEventStore.unbounded()).build();

        ModelRevision revision = ModelRevision.builder("cards", "cards.geo", "GPS Impossible Travel")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .precedents(List.of(
                PrecedentDefinition.geoDistanceKilometers("precedent.geo_distance_km", "card.id", "location"),
                PrecedentDefinition.geoSpeedKilometersPerHour("precedent.geo_speed_kmh", "card.id", "location")
            ))
            .rules(List.of(
                Rule.builder("gps-impossible-travel", "Travel Speed > 900 km/h")
                    .priority(100)
                    .condition(ConditionLeaf.of("precedent.geo_speed_kmh", ComparisonOperator.GREATER_THAN, 900))
                    .score(100)
                    .decision("DECLINE")
                    .reasonCodes("GPS_IMPOSSIBLE_TRAVEL")
                    .build()
            ))
            .build();

        CompiledRevision compiled = engine.compile(revision);
        Instant t0 = Instant.parse("2026-12-13T10:00:00Z");

        // Sao Paulo
        EvaluationResult r1 = engine.evaluate(compiled, EventRecord.of("g1", "cards", t0, Map.of(
            "card", Map.of("id", "CARD-GPS"),
            "location", "-23.5505,-46.6333"
        )));
        assertEquals("APPROVE", r1.decision());

        // Rio de Janeiro (~357 km away) only 10 minutes later -> ~2142 km/h -> DECLINE!
        EvaluationResult r2 = engine.evaluate(compiled, EventRecord.of("g2", "cards", t0.plusSeconds(600), Map.of(
            "card", Map.of("id", "CARD-GPS"),
            "location", "-22.9068,-43.1729"
        )));
        assertEquals("DECLINE", r2.decision());
        assertTrue(((Number) r2.derivedAttributes().get("precedent.geo_distance_km")).doubleValue() > 350.0);
        assertTrue(((Number) r2.derivedAttributes().get("precedent.geo_speed_kmh")).doubleValue() > 2000.0);
        assertTrue(r2.reasonCodes().contains("GPS_IMPOSSIBLE_TRAVEL"));
    }

    @Test
    void evictsOldEventsAccordingToRetentionPolicy() {
        InMemoryEventStore store = InMemoryEventStore.withRetention(RetentionPolicy.of(Duration.ofMinutes(10), 2));
        Instant t0 = Instant.parse("2026-12-13T12:00:00Z");

        store.registerIndex("cards", List.of("card.id"));
        store.record(EventRecord.of("e1", "cards", t0, Map.of("card", Map.of("id", "C1"))));
        store.record(EventRecord.of("e2", "cards", t0.plusSeconds(60), Map.of("card", Map.of("id", "C1"))));
        store.record(EventRecord.of("e3", "cards", t0.plusSeconds(120), Map.of("card", Map.of("id", "C1"))));

        // Max 2 events per mandator -> e1 evicted
        assertEquals(2, store.size("cards"));
        assertEquals(2, store.findWindow("cards", "card.id", "C1", t0, t0.plusSeconds(200), null).size());

        // Advance past 10-minute TTL -> e2 and e3 evicted, only e4 remains
        store.record(EventRecord.of("e4", "cards", t0.plusSeconds(1200), Map.of("card", Map.of("id", "C1"))));
        assertEquals(1, store.size("cards"));
    }
}
