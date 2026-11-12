package dev.yggdrasil.core.simulation;

/**
 * Classification effectiveness metrics computed when simulated events include ground-truth
 * {@code actualLabel} values (e.g. fraud catch rate vs. false positive rate).
 */
public record ConfusionMetrics(
    long labeledEvents,
    long truePositives,
    long falsePositives,
    long falseNegatives,
    long trueNegatives,
    double catchRate,
    double falsePositiveRate,
    double precision
) {
}
