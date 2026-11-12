package dev.yggdrasil.core.simulation;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Configuration for Champion vs. Challenger back-testing simulations.
 *
 * @param positiveLabel     optional ground-truth label representing positive cases (e.g. {@code "FRAUD"})
 * @param alertDecisions    decision codes counted as positive alerts/blocks when computing catch rate and false positive rate
 * @param maxChangedSamples maximum number of per-event diffs kept in {@link SimulationReport#changedSamples()}
 */
public record SimulationConfig(
    String positiveLabel,
    Set<String> alertDecisions,
    int maxChangedSamples
) {

    public SimulationConfig {
        alertDecisions = alertDecisions == null
            ? Set.of()
            : Collections.unmodifiableSet(new LinkedHashSet<>(alertDecisions));
        maxChangedSamples = maxChangedSamples <= 0 ? 100 : maxChangedSamples;
    }

    public static SimulationConfig defaults() {
        return new SimulationConfig(null, Set.of(), 100);
    }

    public static SimulationConfig fraudDefaults() {
        return new SimulationConfig("FRAUD", Set.of("DECLINE", "REVIEW"), 100);
    }
}
