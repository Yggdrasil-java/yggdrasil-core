package dev.yggdrasil.core.simulation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Comparative back-testing report contrasting Champion vs. Challenger revisions
 * over a historical event stream.
 */
public record SimulationReport(
    String mandatorId,
    int totalEvents,
    long durationMicros,
    ModelMetrics champion,
    ModelMetrics challenger,
    Map<String, Map<String, Long>> decisionTransitions,
    long changedEventCount,
    List<SimulationEventDiff> changedSamples
) {

    public SimulationReport {
        if (decisionTransitions == null) {
            decisionTransitions = Map.of();
        } else {
            Map<String, Map<String, Long>> copy = new LinkedHashMap<>();
            decisionTransitions.forEach((k, v) -> copy.put(k, Collections.unmodifiableMap(new LinkedHashMap<>(v))));
            decisionTransitions = Collections.unmodifiableMap(copy);
        }
        changedSamples = changedSamples == null ? List.of() : List.copyOf(changedSamples);
    }
}
