package dev.yggdrasil.core;

import dev.yggdrasil.core.model.AttributeDefinition;
import dev.yggdrasil.core.model.AttributeType;
import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.ConditionNode;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.LogicalOperator;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.operator.NetworkGeolocationOperator;
import dev.yggdrasil.core.model.operator.ReferenceListOperator;
import dev.yggdrasil.core.model.operator.TemporalOperator;
import dev.yggdrasil.core.model.operator.TextOperator;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.profiling.CounterAggregation;
import dev.yggdrasil.core.profiling.CounterDefinition;
import dev.yggdrasil.core.profiling.PrecedentDefinition;
import dev.yggdrasil.core.profiling.PrecedentOperation;
import dev.yggdrasil.core.validation.ModelRevisionValidator;
import dev.yggdrasil.core.validation.ValidationResult;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelRevisionValidatorTest {

    private final ModelRevisionValidator validator = new ModelRevisionValidator();

    @Test
    void acceptsValidModelRevisionWithAttributesAndCompositeIndexes() {
        ModelRevision valid = ModelRevision.builder("cards", "cards.fraud", "Cards Fraud")
            .attributes(List.of(
                AttributeDefinition.required("card.id", "Card ID", AttributeType.STRING),
                AttributeDefinition.required("amount", "Amount", AttributeType.NUMBER),
                AttributeDefinition.enumerated("country", "Country", List.of("BR", "US", "JP"))
            ))
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .counters(List.of(CounterDefinition.sum("counter.sum_1h", List.of("card.id", "merchant.id"), "amount", 3600)))
            .precedents(List.of(PrecedentDefinition.previousValue("precedent.prev_country", "card.id", "country")))
            .rules(List.of(
                Rule.builder("r1", "Country Change")
                    .condition(ConditionLeaf.comparingField("country", ComparisonOperator.NOT_EQUALS, "precedent.prev_country"))
                    .decision("REVIEW")
                    .build(),
                Rule.builder("r2", "Watchlist")
                    .condition(ConditionLeaf.inList("card.id", "blocked_cards"))
                    .decision("DECLINE")
                    .build()
            ))
            .build();

        ValidationResult result = validator.validate(valid);
        assertTrue(result.isValid(), () -> "Expected valid ModelRevision, got: " + result.errors());
    }

    @Test
    void rejectsExcessivelyDeepConditionTrees() {
        ModelRevisionValidator strictValidator = new ModelRevisionValidator(3);

        ConditionNode deepTree = ConditionGroup.and(
            ConditionGroup.or(
                ConditionGroup.not(
                    ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN, 10)
                )
            )
        );

        ModelRevision revision = ModelRevision.builder("cards", "cards.deep", "Deep Tree")
            .rules(List.of(Rule.builder("r-deep", "Too Deep").condition(deepTree).build()))
            .build();

        ValidationResult result = strictValidator.validate(revision);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("maximum allowed depth")));
    }

    @Test
    void validatesNewTemporalCidrGeoFuzzyFactorAndValidityWindowPayloads() {
        ModelRevision invalid = ModelRevision.builder("cards", "cards.ops", "Operator Validation")
            .rules(List.of(
                Rule.builder("bad-cidr", "Bad CIDR")
                    .condition(ConditionLeaf.of("ip", NetworkGeolocationOperator.IP_IN_CIDR, "999.0.0.0/8"))
                    .build(),
                Rule.builder("bad-duration", "Bad Duration")
                    .condition(ConditionLeaf.of("createdAt", TemporalOperator.WITHIN_LAST, "not-a-duration"))
                    .build(),
                Rule.builder("bad-multiple", "Zero Multiple")
                    .condition(ConditionLeaf.of("amount", ComparisonOperator.IS_MULTIPLE_OF, 0))
                    .build(),
                Rule.builder("bad-time", "Bad Time Of Day")
                    .condition(ConditionLeaf.of("_timestamp", TemporalOperator.TIME_OF_DAY_BETWEEN, List.of("99:99", "05:00")))
                    .build(),
                Rule.builder("bad-day", "Bad Day Of Week")
                    .condition(ConditionLeaf.of("_timestamp", TemporalOperator.DAY_OF_WEEK_IN, List.of("FUNDAY")))
                    .build(),
                Rule.builder("bad-geo", "Bad Geo Target")
                    .condition(ConditionLeaf.of("location", NetworkGeolocationOperator.GEO_WITHIN_RADIUS, Map.of("lat", 120, "lon", 0, "km", -1)))
                    .build(),
                Rule.builder("bad-fuzzy", "Bad Fuzzy Threshold")
                    .condition(ConditionLeaf.of("name", TextOperator.FUZZY_MATCH, Map.of("target", "John", "minSimilarity", 1.5)))
                    .build(),
                Rule.builder("bad-window", "Inverted Validity Window")
                    .validFrom(Instant.parse("2026-12-20T00:00:00Z"))
                    .validUntil(Instant.parse("2026-12-10T00:00:00Z"))
                    .condition(new ConditionLeaf("amount", ComparisonOperator.GREATER_THAN, 100, null, 2.0))
                    .build()
            ))
            .build();

        ValidationResult result = validator.validate(invalid);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("Invalid CIDR notation")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("requires a non-negative duration")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("non-zero finite number")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("TIME_OF_DAY_BETWEEN bounds")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("Invalid day of week")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("valid target coordinates")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("minSimilarity in [0.0, 1.0]")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("validFrom must not be after validUntil")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("valueFactor can only be used together with valueField")));
    }

    @Test
    void reportsErrorsAcrossAttributesDecisionsCountersPrecedentsAndRules() {
        ModelRevision invalid = ModelRevision.builder("bad mandator", "bad key", "")
            .version(0)
            .attributes(List.of(
                AttributeDefinition.of("amount", "Amount", AttributeType.NUMBER),
                new AttributeDefinition("amount", "Dup Amount", null, null, false, List.of())
            ))
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("UNKNOWN_DECISION")
            .counters(List.of(
                new CounterDefinition("dup", null, List.of("card.id"), null, CounterAggregation.SUM, 0, true, null)
            ))
            .precedents(List.of(
                new PrecedentDefinition("dup", null, List.of(""), null, PrecedentOperation.PREVIOUS_VALUE, -5L, null)
            ))
            .rules(List.of(
                Rule.builder("r-dup", "Bad Conditions")
                    .decision("NON_EXISTENT")
                    .condition(new ConditionGroup(
                        LogicalOperator.NOT,
                        List.of(
                            ConditionLeaf.of("code", TextOperator.MATCHES_REGEX, "[unclosed"),
                            ConditionLeaf.of("card", ReferenceListOperator.IN_LIST, "   ")
                        )
                    ))
                    .build(),
                Rule.builder("r-dup", "Duplicate")
                    .condition(ConditionLeaf.of("amount", ComparisonOperator.BETWEEN, List.of(10)))
                    .build()
            ))
            .build();

        ValidationResult result = validator.validate(invalid);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.path().equals("mandatorId")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("Duplicate attribute name")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("Attribute type must not be null")));
        assertTrue(result.errors().stream().anyMatch(e -> e.path().equals("defaultDecision")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("requires a non-blank valueField")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("Duplicate derived attribute name")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("Index field must not be blank")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("Unknown decision code")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("Duplicate rule id")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("NOT group must have exactly one child")));
        assertTrue(result.errors().stream().anyMatch(e -> e.message().contains("masterdata list name")));
    }
}
