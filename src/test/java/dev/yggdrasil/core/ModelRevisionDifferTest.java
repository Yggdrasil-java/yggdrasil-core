package dev.yggdrasil.core;

import dev.yggdrasil.core.governance.DiffChangeType;
import dev.yggdrasil.core.governance.ModelRevisionDiffer;
import dev.yggdrasil.core.governance.RevisionDiffReport;
import dev.yggdrasil.core.governance.RevisionEntryDiff;
import dev.yggdrasil.core.governance.RevisionSectionDiff;
import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.RevisionStatus;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.model.RuleMode;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.operator.ReferenceListOperator;
import dev.yggdrasil.core.profiling.CounterDefinition;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelRevisionDifferTest {

    private final ModelRevisionDiffer differ = new ModelRevisionDiffer();

    @Test
    void detectsAddedRemovedModifiedRulesAndProfilingIndexImpact() {
        ModelRevision champion = ModelRevision.builder("bank-br", "cards.fraud", "Fraud v1")
            .id("cards.fraud-v1")
            .version(1)
            .status(RevisionStatus.CHAMPION)
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .counters(List.of(
                CounterDefinition.count("counter.card_tx_10m", "card.id", 600L)
            ))
            .rules(List.of(
                Rule.builder("r-amount", "High Amount")
                    .priority(100)
                    .condition(ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN_OR_EQUALS, 5000))
                    .score(60.0)
                    .decision("REVIEW")
                    .build(),
                Rule.builder("r-legacy", "Legacy Rule")
                    .priority(50)
                    .condition(ConditionLeaf.of("country", ComparisonOperator.EQUALS, "XX"))
                    .score(40.0)
                    .decision("CHALLENGE")
                    .build()
            ))
            .build();

        ModelRevision challenger = ModelRevision.builder("bank-br", "cards.fraud", "Fraud v2")
            .id("cards.fraud-v2")
            .version(2)
            .status(RevisionStatus.CHALLENGER)
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .counters(List.of(
                CounterDefinition.count("counter.card_tx_10m", "card.id", 600L),
                CounterDefinition.sum("counter.card_merchant_24h", List.of("card.id", "merchant.id"), "amount", 86_400L)
            ))
            .rules(List.of(
                Rule.builder("r-amount", "High Amount")
                    .priority(100)
                    .mode(RuleMode.ACTIVE)
                    .condition(ConditionGroup.and(
                        ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN_OR_EQUALS, 3000),
                        ConditionLeaf.of("card.bin", ReferenceListOperator.IN_LIST, "high_risk_bins")
                    ))
                    .score(80.0)
                    .decision("DECLINE")
                    .build(),
                Rule.builder("r-new-velocity", "Merchant Velocity")
                    .priority(90)
                    .condition(ConditionLeaf.of("counter.card_merchant_24h", ComparisonOperator.GREATER_THAN, 10000))
                    .score(70.0)
                    .decision("DECLINE")
                    .build()
            ))
            .build();

        RevisionDiffReport report = differ.diff(champion, challenger);

        assertFalse(report.initialDeployment());
        assertTrue(report.hasChanges());
        assertTrue(report.impactSummary().affectsLiveDecisions());
        assertEquals(List.of(List.of("card.id", "merchant.id")), report.impactSummary().addedProfilingIndexes());
        assertEquals(List.of("high_risk_bins"), report.impactSummary().addedReferenceLists());

        RevisionSectionDiff rulesSection = report.sections().stream()
            .filter(s -> "rules".equals(s.sectionName()))
            .findFirst()
            .orElseThrow();
        assertEquals(1, rulesSection.addedCount());
        assertEquals(1, rulesSection.removedCount());
        assertEquals(1, rulesSection.modifiedCount());

        RevisionEntryDiff amountDiff = rulesSection.entries().stream()
            .filter(e -> "r-amount".equals(e.itemId()))
            .findFirst()
            .orElseThrow();
        assertEquals(DiffChangeType.MODIFIED, amountDiff.changeType());
        assertTrue(amountDiff.fieldChanges().stream().anyMatch(fc -> "score".equals(fc.fieldName())));
        assertTrue(amountDiff.fieldChanges().stream().anyMatch(fc -> "decision".equals(fc.fieldName())));
        assertTrue(amountDiff.fieldChanges().stream().anyMatch(fc -> "condition".equals(fc.fieldName())));
    }

    @Test
    void handlesInitialDeploymentWhenNoChampionExists() {
        ModelRevision firstChallenger = ModelRevision.builder("bank-br", "pix.fraud", "PIX v1")
            .id("pix.fraud-v1")
            .version(1)
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .rules(List.of(
                Rule.builder("r1", "PIX Alto Valor")
                    .priority(100)
                    .condition(ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN, 3000))
                    .decision("REVIEW")
                    .build()
            ))
            .build();

        RevisionDiffReport report = differ.diff(null, firstChallenger);
        assertTrue(report.initialDeployment());
        assertTrue(report.hasChanges());
        assertEquals(1, report.impactSummary().addedCount() - DecisionDefinition.fraudDefaults().size());
    }

    @Test
    void reportsNoChangesWhenRevisionsAreIdentical() {
        ModelRevision rev = ModelRevision.builder("bank-br", "cards.fraud", "Fraud v1")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .build();

        RevisionDiffReport report = differ.diff(rev, rev);
        assertFalse(report.hasChanges());
        assertEquals(0, report.impactSummary().totalChanges());
    }
}
