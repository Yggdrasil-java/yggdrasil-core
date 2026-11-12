package dev.yggdrasil.core.simulation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Aggregated performance metrics for a single revision (Champion or Challenger) during simulation.
 */
public record ModelMetrics(
    String revisionId,
    int revisionVersion,
    Map<String, Long> decisionCounts,
    double averageScore,
    double maxScore,
    List<RuleHitMetric> ruleHits,
    ConfusionMetrics confusionMetrics
) {

    public ModelMetrics {
        decisionCounts = decisionCounts == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(decisionCounts));
        ruleHits = ruleHits == null ? List.of() : List.copyOf(ruleHits);
    }
}
