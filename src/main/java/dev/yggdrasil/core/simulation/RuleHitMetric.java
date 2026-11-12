package dev.yggdrasil.core.simulation;

/**
 * Firing statistics for a single rule across a simulation run.
 */
public record RuleHitMetric(
    String ruleId,
    String ruleName,
    long hitCount,
    double hitRate
) {
}
