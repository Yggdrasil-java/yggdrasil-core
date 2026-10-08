package dev.yggdrasil.core.evaluator;

import dev.yggdrasil.core.model.operator.Operator;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe registry mapping {@link Operator} instances to their {@link OperatorEvaluator}
 * implementations. Allows overriding or extending operator behavior without modifying the engine.
 */
public final class OperatorRegistry {

    private final Map<Operator, OperatorEvaluator> evaluators;

    private OperatorRegistry(Map<Operator, OperatorEvaluator> evaluators) {
        this.evaluators = new ConcurrentHashMap<>(evaluators);
    }

    public static OperatorRegistry withDefaults() {
        return new OperatorRegistry(DefaultOperators.createDefaults());
    }

    public OperatorRegistry register(Operator operator, OperatorEvaluator evaluator) {
        Objects.requireNonNull(operator, "operator must not be null");
        Objects.requireNonNull(evaluator, "evaluator must not be null");
        evaluators.put(operator, evaluator);
        return this;
    }

    public OperatorEvaluator get(Operator operator) {
        OperatorEvaluator evaluator = operator == null ? null : evaluators.get(operator);
        if (evaluator == null) {
            throw new IllegalArgumentException("No evaluator registered for operator: " + operator);
        }
        return evaluator;
    }
}
