package dev.yggdrasil.core.simulation;

import dev.yggdrasil.core.engine.EvaluationResult;

import java.util.List;

/**
 * Result of replaying a historical event stream against a single model revision.
 */
record SimulationReplayOutcome(
    ModelMetrics metrics,
    List<EvaluationResult> results
) {
}
