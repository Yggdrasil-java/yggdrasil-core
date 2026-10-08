package dev.yggdrasil.core.evaluator;

/**
 * Evaluates a single comparison between an actual fact value and an expected rule value.
 */
@FunctionalInterface
public interface OperatorEvaluator {

    boolean evaluate(Object actual, Object expected, EvaluationContext context);

    default boolean evaluate(Object actual, Object expected) {
        return evaluate(actual, expected, EvaluationContext.empty());
    }
}
