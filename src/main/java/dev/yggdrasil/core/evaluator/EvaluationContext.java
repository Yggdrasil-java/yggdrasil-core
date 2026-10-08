package dev.yggdrasil.core.evaluator;

import dev.yggdrasil.core.masterdata.ListProvider;

import java.time.Instant;

/**
 * Runtime context passed to {@link OperatorEvaluator} implementations, providing
 * mandator scope, masterdata {@link ListProvider} access, and deterministic {@code evaluationTime}
 * (aligned with the incoming event's timestamp so simulations replay temporal rules accurately).
 */
public record EvaluationContext(
    String mandatorId,
    ListProvider listProvider,
    Instant evaluationTime
) {

    public EvaluationContext {
        listProvider = listProvider == null ? ListProvider.empty() : listProvider;
        evaluationTime = evaluationTime == null ? Instant.now() : evaluationTime;
    }

    public EvaluationContext(String mandatorId, ListProvider listProvider) {
        this(mandatorId, listProvider, Instant.now());
    }

    public static EvaluationContext empty() {
        return new EvaluationContext(null, ListProvider.empty(), Instant.now());
    }

    public static EvaluationContext at(Instant evaluationTime) {
        return new EvaluationContext(null, ListProvider.empty(), evaluationTime);
    }
}
