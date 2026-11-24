package dev.yggdrasil.core;

import dev.yggdrasil.core.engine.CompiledRevision;
import dev.yggdrasil.core.engine.EvaluationOptions;
import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.GroupTrace;
import dev.yggdrasil.core.engine.RuleEngine;
import dev.yggdrasil.core.engine.TraceLevel;
import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.ExecutionStrategy;
import dev.yggdrasil.core.model.FinalRule;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.RevisionStatus;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.model.RuleMode;
import dev.yggdrasil.core.model.ScoreMode;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.resolver.FactContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleEngineTest {

    private RuleEngine engine;

    @BeforeEach
    void setUp() {
        engine = new RuleEngine();
    }

    @Test
    void accumulatesScoreCollectsReasonCodesAndAppliesFinalRules() {
        Rule highAmountRule = Rule.builder("high-amount", "High Transaction Amount")
            .priority(100)
            .condition(ConditionLeaf.of("tx.amount", ComparisonOperator.GREATER_THAN_OR_EQUALS, 5000))
            .score(45.0, ScoreMode.ADD)
            .reasonCodes("HIGH_AMOUNT")
            .build();

        Rule foreignCountryRule = Rule.builder("foreign-country", "Foreign Country")
            .priority(90)
            .condition(ConditionLeaf.of("tx.country", ComparisonOperator.NOT_EQUALS, "BR"))
            .score(40.0, ScoreMode.ADD)
            .decision("REVIEW")
            .reasonCodes("FOREIGN_COUNTRY")
            .build();

        FinalRule declineThreshold = FinalRule.builder("final-decline", "Decline on High Risk Score")
            .priority(100)
            .condition(ConditionLeaf.of("_score", ComparisonOperator.GREATER_THAN_OR_EQUALS, 80))
            .decision("DECLINE")
            .reasonCodes("SCORE_THRESHOLD_EXCEEDED")
            .output(Map.of("action", "BLOCK_CARD"))
            .build();

        FinalRule reviewThreshold = FinalRule.builder("final-review", "Review on Medium Score")
            .priority(50)
            .condition(ConditionLeaf.of("_score", ComparisonOperator.GREATER_THAN_OR_EQUALS, 40))
            .decision("REVIEW")
            .build();

        ModelRevision revision = ModelRevision.builder("payments-pix", "pix.fraud", "PIX Fraud Model")
            .version(1)
            .status(RevisionStatus.CHAMPION)
            .executionStrategy(ExecutionStrategy.ALL_MATCHES)
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .rules(List.of(foreignCountryRule, highAmountRule))
            .finalRules(List.of(reviewThreshold, declineThreshold))
            .build();

        EvaluationResult result = engine.evaluate(revision, Map.of(
            "tx", Map.of("amount", 7500.0, "country", "US")
        ));

        assertTrue(result.matched());
        assertEquals(85.0, result.score());
        assertEquals("DECLINE", result.decision());
        assertEquals(List.of("HIGH_AMOUNT", "FOREIGN_COUNTRY", "SCORE_THRESHOLD_EXCEEDED"), result.reasonCodes());
        assertEquals("BLOCK_CARD", result.finalOutput().get("action"));
        assertNotNull(result.matchedFinalRule());
        assertEquals("final-decline", result.matchedFinalRule().ruleId());
        assertTrue(result.finalRuleTraces().get(0).matched());
        assertTrue(result.finalRuleTraces().get(1).skipped());
    }

    @Test
    void supportsCompiledRevisionAndConfigurableTraceLevels() {
        Rule matchedRule = Rule.builder("r-match", "Matches")
            .priority(100)
            .condition(ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN, 100))
            .score(60)
            .decision("REVIEW")
            .build();

        Rule unmatchedRule = Rule.builder("r-miss", "Misses")
            .priority(50)
            .condition(ConditionLeaf.of("country", ComparisonOperator.EQUALS, "XX"))
            .score(100)
            .decision("DECLINE")
            .build();

        ModelRevision revision = ModelRevision.builder("cards", "cards.trace", "Trace Test")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .rules(List.of(unmatchedRule, matchedRule))
            .build();

        CompiledRevision compiled = engine.compile(revision);
        EventRecord event = EventRecord.of("cards", Map.of("amount", 250, "country", "BR"));

        EvaluationResult full = engine.evaluate(compiled, event, new EvaluationOptions(false, TraceLevel.FULL));
        EvaluationResult matchedOnly = engine.evaluate(compiled, event, new EvaluationOptions(false, TraceLevel.MATCHED_ONLY));
        EvaluationResult none = engine.evaluate(compiled, event, new EvaluationOptions(false, TraceLevel.NONE));

        // Decisions and scores are identical across trace levels
        assertEquals("REVIEW", full.decision());
        assertEquals("REVIEW", matchedOnly.decision());
        assertEquals("REVIEW", none.decision());
        assertEquals(60.0, none.score());

        assertEquals(2, full.ruleTraces().size());
        assertEquals(1, matchedOnly.ruleTraces().size());
        assertEquals("r-match", matchedOnly.ruleTraces().get(0).ruleId());
        assertTrue(none.ruleTraces().isEmpty());
    }

    @Test
    void resolvesDecisionConflictBySeverityAndSupportsFirstMatch() {
        Rule challengeRule = Rule.builder("r-challenge", "Challenge Rule")
            .priority(100)
            .condition(ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN, 100))
            .decision("CHALLENGE")
            .output(Map.of("stepUp", "OTP"))
            .build();

        Rule declineRule = Rule.builder("r-decline", "Decline Rule")
            .priority(50)
            .condition(ConditionLeaf.of("risky", ComparisonOperator.EQUALS, true))
            .decision("DECLINE")
            .output(Map.of("stepUp", "NONE", "blocked", true))
            .build();

        ModelRevision allMatchesRevision = ModelRevision.builder("cards", "cards.auth", "Cards Auth")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .executionStrategy(ExecutionStrategy.ALL_MATCHES)
            .rules(List.of(challengeRule, declineRule))
            .build();

        EvaluationResult allResult = engine.evaluate(allMatchesRevision, Map.of("amount", 500, "risky", true));
        assertEquals("DECLINE", allResult.decision());
        assertEquals("OTP", allResult.finalOutput().get("stepUp"));
        assertEquals(true, allResult.finalOutput().get("blocked"));

        ModelRevision firstMatchRevision = ModelRevision.builder("cards", "cards.auth", "Cards Auth")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .executionStrategy(ExecutionStrategy.FIRST_MATCH)
            .rules(List.of(challengeRule, declineRule))
            .build();

        EvaluationResult firstResult = engine.evaluate(firstMatchRevision, Map.of("amount", 500, "risky", true));
        assertEquals("CHALLENGE", firstResult.decision());
        assertEquals(1, firstResult.matchedRules().size());
        assertTrue(firstResult.ruleTraces().get(1).skipped());
    }

    @Test
    void evaluatesShadowRulesSilentlyAndRespectsRuleValidityWindowAndValueFactor() {
        Instant windowStart = Instant.parse("2026-12-01T00:00:00Z");
        Instant windowEnd = Instant.parse("2026-12-10T23:59:59Z");

        Rule shadowRule = Rule.builder("shadow-spike", "Shadow 3x Average Spike")
            .priority(100)
            .shadow()
            .condition(ConditionLeaf.comparingField("amount", ComparisonOperator.GREATER_THAN, "baselineAvg", 3.0))
            .score(100)
            .decision("DECLINE")
            .reasonCodes("SHADOW_SPIKE")
            .build();

        Rule temporaryRule = Rule.builder("temp-campaign", "Temporary Holiday Rule")
            .priority(90)
            .validFrom(windowStart)
            .validUntil(windowEnd)
            .condition(ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN, 500))
            .score(50)
            .decision("REVIEW")
            .reasonCodes("TEMP_CAMPAIGN")
            .build();

        ModelRevision revision = ModelRevision.builder("cards", "cards.shadow", "Shadow & Validity")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .rules(List.of(shadowRule, temporaryRule))
            .build();

        // Inside validity window (Dec 5): temporaryRule fires (REVIEW, score 50), shadowRule observed silently!
        EvaluationResult inside = engine.evaluate(revision, EventRecord.of(
            "e1", "cards", Instant.parse("2026-12-05T12:00:00Z"),
            Map.of("amount", 1000, "baselineAvg", 200)
        ), false);

        assertEquals("REVIEW", inside.decision());
        assertEquals(50.0, inside.score());
        assertEquals(List.of("TEMP_CAMPAIGN"), inside.reasonCodes());
        assertEquals(1, inside.matchedRules().size());
        assertEquals(1, inside.shadowMatchedRules().size());
        assertEquals("shadow-spike", inside.shadowMatchedRules().get(0).ruleId());
        assertEquals(RuleMode.SHADOW, inside.ruleTraces().get(0).mode());

        // Outside validity window (Dec 15): temporaryRule skipped, shadowRule still observed, decision stays APPROVE!
        EvaluationResult outside = engine.evaluate(revision, EventRecord.of(
            "e2", "cards", Instant.parse("2026-12-15T12:00:00Z"),
            Map.of("amount", 1000, "baselineAvg", 200)
        ), false);

        assertEquals("APPROVE", outside.decision());
        assertEquals(0.0, outside.score());
        assertTrue(outside.matchedRules().isEmpty());
        assertEquals(1, outside.shadowMatchedRules().size());
        assertTrue(outside.ruleTraces().get(1).skipped());
    }

    @Test
    void handlesOverflowListIndexGracefullyWithoutThrowing() {
        FactContext facts = FactContext.of(Map.of(
            "items", List.of(Map.of("sku", "ABC"))
        ));

        assertEquals("ABC", facts.resolve("items[0].sku"));
        assertNull(facts.resolve("items[99999999999999999].sku"));
        assertNull(facts.resolve("items.99999999999999999.sku"));
    }

    @Test
    void fallsBackToDefaultDecisionAndOutputWhenNoRuleMatches() {
        Rule rule = Rule.builder("r1", "Only High Risk")
            .priority(10)
            .condition(ConditionGroup.and(
                ConditionLeaf.of("customer.age", ComparisonOperator.LESS_THAN, 18),
                ConditionGroup.not(ConditionLeaf.of("customer.verified", ComparisonOperator.EQUALS, true))
            ))
            .decision("DECLINE")
            .build();

        ModelRevision revision = ModelRevision.builder("onboarding", "kyc.check", "KYC Check")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .rules(List.of(rule))
            .defaultOutput(Map.of("tier", "STANDARD"))
            .build();

        EvaluationResult result = engine.evaluate(revision, Map.of(
            "customer", Map.of("age", 30, "verified", true)
        ));

        assertFalse(result.matched());
        assertEquals("APPROVE", result.decision());
        assertEquals("STANDARD", result.finalOutput().get("tier"));
        assertInstanceOf(GroupTrace.class, result.ruleTraces().get(0).conditionTrace());
    }
}
