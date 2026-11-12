package dev.yggdrasil.core.simulation;

import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.MatchedRule;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.profiling.EventRecord;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Stateful per-revision accumulator computing decision distributions, score statistics,
 * rule hit counts, and labeled confusion matrix metrics during a simulation replay.
 */
final class SimulationMetricsAccumulator {

    private final ModelRevision revision;
    private final SimulationConfig config;
    private final Map<String, Long> decisionCounts = new LinkedHashMap<>();
    private final Map<String, Long> ruleHitCounts = new LinkedHashMap<>();
    private final Map<String, String> ruleNames = new LinkedHashMap<>();
    private double scoreSum = 0.0;
    private double maxScore = 0.0;
    private boolean hasEvents = false;

    private long labeledEvents = 0;
    private long truePositives = 0;
    private long falsePositives = 0;
    private long falseNegatives = 0;
    private long trueNegatives = 0;

    SimulationMetricsAccumulator(ModelRevision revision, SimulationConfig config) {
        this.revision = revision;
        this.config = config;
        revision.rules().stream().filter(Objects::nonNull).forEach(rule -> {
            ruleHitCounts.put(rule.id(), 0L);
            ruleNames.put(rule.id(), rule.name());
        });
    }

    void record(EventRecord event, EvaluationResult result) {
        String decisionKey = SimulationEngine.normalizeDecision(result.decision());
        decisionCounts.merge(decisionKey, 1L, Long::sum);

        scoreSum += result.score();
        maxScore = hasEvents ? Math.max(maxScore, result.score()) : result.score();
        hasEvents = true;

        for (MatchedRule matched : result.matchedRules()) {
            ruleHitCounts.merge(matched.ruleId(), 1L, Long::sum);
            ruleNames.putIfAbsent(matched.ruleId(), matched.ruleName());
        }
        for (MatchedRule shadowMatched : result.shadowMatchedRules()) {
            ruleHitCounts.merge(shadowMatched.ruleId(), 1L, Long::sum);
            ruleNames.putIfAbsent(shadowMatched.ruleId(), shadowMatched.ruleName());
        }

        if (config.positiveLabel() != null
            && !config.positiveLabel().isBlank()
            && !config.alertDecisions().isEmpty()
            && event.actualLabel() != null
            && !event.actualLabel().isBlank()) {
            labeledEvents++;
            boolean actualPositive = config.positiveLabel().equalsIgnoreCase(event.actualLabel());
            boolean predictedPositive = result.decision() != null && config.alertDecisions().contains(result.decision());

            if (actualPositive && predictedPositive) {
                truePositives++;
            } else if (!actualPositive && predictedPositive) {
                falsePositives++;
            } else if (actualPositive) {
                falseNegatives++;
            } else {
                trueNegatives++;
            }
        }
    }

    ModelMetrics build(int totalEvents) {
        double averageScore = totalEvents == 0 ? 0.0 : scoreSum / totalEvents;

        List<RuleHitMetric> ruleHits = ruleHitCounts.entrySet().stream()
            .map(entry -> new RuleHitMetric(
                entry.getKey(),
                ruleNames.getOrDefault(entry.getKey(), entry.getKey()),
                entry.getValue(),
                totalEvents == 0 ? 0.0 : (double) entry.getValue() / totalEvents
            ))
            .toList();

        ConfusionMetrics confusion = null;
        if (labeledEvents > 0) {
            double catchRate = (truePositives + falseNegatives) == 0
                ? 0.0
                : (double) truePositives / (truePositives + falseNegatives);
            double falsePositiveRate = (falsePositives + trueNegatives) == 0
                ? 0.0
                : (double) falsePositives / (falsePositives + trueNegatives);
            double precision = (truePositives + falsePositives) == 0
                ? 0.0
                : (double) truePositives / (truePositives + falsePositives);
            confusion = new ConfusionMetrics(
                labeledEvents,
                truePositives,
                falsePositives,
                falseNegatives,
                trueNegatives,
                catchRate,
                falsePositiveRate,
                precision
            );
        }

        return new ModelMetrics(
            revision.id(),
            revision.version(),
            decisionCounts,
            averageScore,
            maxScore,
            ruleHits,
            confusion
        );
    }
}
