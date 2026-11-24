package dev.yggdrasil.core;

import dev.yggdrasil.core.concurrency.BoundedConcurrentCache;
import dev.yggdrasil.core.concurrency.VirtualExecutors;
import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.RuleEngine;
import dev.yggdrasil.core.evaluator.OperatorRegistry;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.model.ScoreMode;
import dev.yggdrasil.core.model.operator.CollectionOperator;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.operator.NetworkGeolocationOperator;
import dev.yggdrasil.core.model.operator.NullabilityOperator;
import dev.yggdrasil.core.model.operator.Operator;
import dev.yggdrasil.core.model.operator.OperatorCategory;
import dev.yggdrasil.core.model.operator.ReferenceListOperator;
import dev.yggdrasil.core.model.operator.TemporalOperator;
import dev.yggdrasil.core.model.operator.TextOperator;
import dev.yggdrasil.core.serialization.ModelSerializer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OperatorCatalogAndHierarchyTest {

    @Test
    void registersAll47CategorizedOperatorsWithUniqueCodesAndRoundTripLookup() {
        List<Operator> all = Operator.all();
        OperatorRegistry registry = OperatorRegistry.withDefaults();

        assertEquals(47, all.size());
        Set<String> seenCodes = new HashSet<>();
        Set<OperatorCategory> seenCategories = new HashSet<>();

        for (Operator op : all) {
            assertTrue(seenCodes.add(op.code()), "Duplicate operator code: " + op.code());
            assertNotNull(op.category());
            assertNotNull(op.expectedValueKind());
            assertSame(op, Operator.fromCode(op.code()));
            assertNotNull(registry.get(op));
            seenCategories.add(op.category());
        }

        assertEquals(OperatorCategory.values().length, seenCategories.size());
        assertThrows(IllegalArgumentException.class, () -> Operator.fromCode("UNKNOWN_OPERATOR"));
    }

    @Test
    void serializesAndDeserializesEveryOperatorCategoryAsFlatJsonCode() {
        ModelSerializer serializer = new ModelSerializer();
        List<Operator> samples = List.of(
            ComparisonOperator.IS_MULTIPLE_OF,
            TextOperator.FUZZY_MATCH,
            CollectionOperator.CONTAINS_ANY,
            ReferenceListOperator.PREFIX_IN_LIST,
            TemporalOperator.TIME_OF_DAY_BETWEEN,
            NetworkGeolocationOperator.IP_IN_CIDR,
            NullabilityOperator.IS_BLANK
        );

        for (Operator sample : samples) {
            ConditionLeaf leaf = ConditionLeaf.of("sampleField", sample, "sampleValue");
            String json = serializer.toJson(leaf);
            assertTrue(json.contains("\"operator\":\"" + sample.code() + "\""), "Expected flat operator code in: " + json);

            ConditionLeaf restored = serializer.jsonMapper().readValue(json, ConditionLeaf.class);
            assertSame(sample, restored.operator());
        }
    }

    @Test
    void appliesScoreModeSetAndMaximumCorrectly() {
        RuleEngine engine = new RuleEngine();
        ModelRevision revision = ModelRevision.builder("credit", "credit.scoring", "Credit Scoring")
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .rules(List.of(
                Rule.builder("r1", "Base Score")
                    .priority(100)
                    .condition(ConditionLeaf.of("income", Operator.fromCode("GREATER_THAN"), 1000))
                    .score(40.0, ScoreMode.ADD)
                    .build(),
                Rule.builder("r2", "Maximum Floor")
                    .priority(90)
                    .condition(ConditionLeaf.of("yearsEmployed", ComparisonOperator.GREATER_THAN_OR_EQUALS, 5))
                    .score(75.0, ScoreMode.MAXIMUM)
                    .build(),
                Rule.builder("r3", "Hard Override")
                    .priority(80)
                    .condition(ConditionLeaf.of("defaulted", ComparisonOperator.EQUALS, true))
                    .score(10.0, ScoreMode.SET)
                    .build()
            ))
            .build();

        EvaluationResult elevated = engine.evaluate(revision, Map.of(
            "income", 5000, "yearsEmployed", 6, "defaulted", false
        ));
        assertEquals(75.0, elevated.score());

        EvaluationResult overridden = engine.evaluate(revision, Map.of(
            "income", 5000, "yearsEmployed", 6, "defaulted", true
        ));
        assertEquals(10.0, overridden.score());
    }

    @Test
    void boundsCacheSizeUnderConcurrentVirtualThreadAccess() {
        BoundedConcurrentCache<String, Integer> cache = new BoundedConcurrentCache<>(32);
        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            final int idx = i;
            tasks.add(() -> cache.getOrCompute("key-" + idx, k -> idx * 2));
        }

        List<Integer> results = VirtualExecutors.runAll(tasks, 16);
        assertEquals(200, results.size());
        assertEquals(0, results.get(0));
        assertEquals(398, results.get(199));
        assertTrue(cache.size() <= 32, "Cache size exceeded bound: " + cache.size());
    }
}
