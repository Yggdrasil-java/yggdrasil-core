package dev.yggdrasil.core;

import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.RuleEngine;
import dev.yggdrasil.core.model.AttributeDefinition;
import dev.yggdrasil.core.model.AttributeType;
import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.FinalRule;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.RevisionStatus;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.profiling.CounterDefinition;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.profiling.PrecedentDefinition;
import dev.yggdrasil.core.serialization.ModelSerializer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelSerializerTest {

    private final ModelSerializer serializer = new ModelSerializer();
    private final RuleEngine engine = new RuleEngine();

    @Test
    void roundTripsFullModelRevisionAndSerializesEvaluationResult() {
        ModelRevision original = ModelRevision.builder("payments", "pix.fraud", "PIX Fraud")
            .id("pix-v1")
            .version(1)
            .status(RevisionStatus.CHAMPION)
            .attributes(List.of(
                AttributeDefinition.required("accountId", "Account ID", AttributeType.STRING),
                AttributeDefinition.required("amount", "Amount", AttributeType.NUMBER),
                AttributeDefinition.of("ip", "IP Address", AttributeType.STRING)
            ))
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .counters(List.of(CounterDefinition.count("counter.tx_10m", List.of("accountId", "ip"), 600)))
            .precedents(List.of(PrecedentDefinition.previousValue("precedent.prev_ip", "accountId", "ip")))
            .rules(List.of(
                Rule.builder("high-amount", "High Amount")
                    .priority(100)
                    .condition(ConditionGroup.and(
                        ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN_OR_EQUALS, 1000),
                        ConditionLeaf.comparingField("ip", ComparisonOperator.NOT_EQUALS, "precedent.prev_ip")
                    ))
                    .score(85.0)
                    .reasonCodes("HIGH_AMOUNT_NEW_IP")
                    .build()
            ))
            .finalRules(List.of(
                FinalRule.builder("final-decline", "Decline >= 80")
                    .priority(100)
                    .condition(ConditionLeaf.of("_score", ComparisonOperator.GREATER_THAN_OR_EQUALS, 80))
                    .decision("DECLINE")
                    .output(Map.of("notify", true))
                    .build()
            ))
            .build();

        String json = serializer.toPrettyJson(original);
        ModelRevision restored = serializer.revisionFromJson(json);

        assertEquals(original, restored);

        EventRecord event = serializer.eventFromJson("""
            {
              "eventId": "evt-100",
              "mandatorId": "payments",
              "timestamp": "2026-12-13T15:00:00Z",
              "facts": {
                "accountId": "ACC-1",
                "amount": 2500,
                "ip": "203.0.113.10"
              }
            }
            """);

        EvaluationResult result = engine.evaluate(restored, event, false);
        assertEquals("DECLINE", result.decision());
        assertEquals(85.0, result.score());

        String resultJson = serializer.toJson(result);
        assertTrue(resultJson.contains("\"mandatorId\":\"payments\""));
        assertTrue(resultJson.contains("\"decision\":\"DECLINE\""));
        assertTrue(resultJson.contains("\"derivedAttributes\""));
    }
}
