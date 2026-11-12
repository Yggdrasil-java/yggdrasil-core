package dev.yggdrasil.core.simulation;

import java.time.Instant;
import java.util.List;

/**
 * Per-event comparison captured when Challenger produced a different decision than Champion.
 */
public record SimulationEventDiff(
    String eventId,
    Instant timestamp,
    String actualLabel,
    String championDecision,
    String challengerDecision,
    double championScore,
    double challengerScore,
    List<String> championMatchedRules,
    List<String> challengerMatchedRules
) {

    public SimulationEventDiff {
        championMatchedRules = championMatchedRules == null ? List.of() : List.copyOf(championMatchedRules);
        challengerMatchedRules = challengerMatchedRules == null ? List.of() : List.copyOf(challengerMatchedRules);
    }
}
