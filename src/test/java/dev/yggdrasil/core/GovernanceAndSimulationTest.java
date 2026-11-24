package dev.yggdrasil.core;

import dev.yggdrasil.core.engine.RuleEngine;
import dev.yggdrasil.core.governance.PromotionResult;
import dev.yggdrasil.core.governance.RevisionGovernanceException;
import dev.yggdrasil.core.governance.RevisionManager;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.RevisionStatus;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.simulation.SimulationConfig;
import dev.yggdrasil.core.simulation.SimulationEngine;
import dev.yggdrasil.core.simulation.SimulationReport;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GovernanceAndSimulationTest {

    @Test
    void enforcesChampionChallengerLifecycleAndSimulatesBacktestImpact() {
        RevisionManager revisionManager = new RevisionManager();

        // Champion v1: only declines amounts >= 1000
        ModelRevision champion = ModelRevision.builder("pix", "pix.rules", "PIX Fraud")
            .id("pix-v1")
            .version(1)
            .status(RevisionStatus.CHAMPION)
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .rules(List.of(
                Rule.builder("high-val", "High Value")
                    .priority(100)
                    .condition(ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN_OR_EQUALS, 1000))
                    .score(100)
                    .decision("DECLINE")
                    .build()
            ))
            .build();

        // Champions are immutable
        assertThrows(RevisionGovernanceException.class, () -> revisionManager.assertEditable(champion));

        // Fork Challenger v2 and tighten threshold to >= 500
        ModelRevision forked = revisionManager.createChallengerFrom(champion, "pix-v2", 2);
        revisionManager.assertEditable(forked);

        ModelRevision challenger = ModelRevision.builder("pix", "pix.rules", "PIX Fraud")
            .id(forked.id())
            .version(forked.version())
            .status(RevisionStatus.CHALLENGER)
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .rules(List.of(
                Rule.builder("high-val", "High Value (Tightened)")
                    .priority(100)
                    .condition(ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN_OR_EQUALS, 500))
                    .score(100)
                    .decision("DECLINE")
                    .build()
            ))
            .build();

        Instant base = Instant.parse("2026-12-13T12:00:00Z");
        List<EventRecord> history = List.of(
            EventRecord.labeled("tx-1", "pix", base, Map.of("amount", 1200), "FRAUD"),
            EventRecord.labeled("tx-2", "pix", base.plusSeconds(10), Map.of("amount", 700), "FRAUD"),
            EventRecord.labeled("tx-3", "pix", base.plusSeconds(20), Map.of("amount", 600), "LEGIT"),
            EventRecord.labeled("tx-4", "pix", base.plusSeconds(30), Map.of("amount", 100), "LEGIT")
        );

        SimulationEngine simulator = new SimulationEngine(new RuleEngine());
        SimulationReport report = simulator.simulate(champion, challenger, history, SimulationConfig.fraudDefaults());

        assertEquals(4, report.totalEvents());
        assertEquals(2L, report.changedEventCount());
        assertEquals(2, report.changedSamples().size());
        assertEquals(2L, report.decisionTransitions().get("APPROVE").get("DECLINE"));

        // Champion caught 1/2 frauds (50%), 0/2 false positives (0%)
        assertNotNull(report.champion().confusionMetrics());
        assertEquals(0.5, report.champion().confusionMetrics().catchRate());
        assertEquals(0.0, report.champion().confusionMetrics().falsePositiveRate());

        // Challenger caught 2/2 frauds (100%), 1/2 false positives (50%)
        assertNotNull(report.challenger().confusionMetrics());
        assertEquals(1.0, report.challenger().confusionMetrics().catchRate());
        assertEquals(0.5, report.challenger().confusionMetrics().falsePositiveRate());

        // Promote Challenger -> Champion
        PromotionResult promotion = revisionManager.promoteChallenger(challenger, champion);
        assertEquals(RevisionStatus.CHAMPION, promotion.newChampion().status());
        assertEquals("pix-v2", promotion.newChampion().id());
        assertEquals(RevisionStatus.ARCHIVED, promotion.archivedChampion().status());
        assertEquals("pix-v1", promotion.archivedChampion().id());
        assertTrue(promotion.newChampion().version() > promotion.archivedChampion().version());
    }
}
