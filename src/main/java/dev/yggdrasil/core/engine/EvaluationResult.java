package dev.yggdrasil.core.engine;

import dev.yggdrasil.core.model.RevisionStatus;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Complete outcome of evaluating a {@link dev.yggdrasil.core.model.ModelRevision} against an event,
 * including final decision, risk score, reason codes, active & shadow matched rules,
 * computed profiling attributes (counters & precedents), and step-by-step execution traces.
 */
public record EvaluationResult(
    String mandatorId,
    String revisionId,
    String revisionKey,
    int revisionVersion,
    RevisionStatus revisionStatus,
    String eventId,
    boolean matched,
    String decision,
    double score,
    List<String> reasonCodes,
    List<MatchedRule> matchedRules,
    List<MatchedRule> shadowMatchedRules,
    MatchedRule matchedFinalRule,
    Map<String, Object> finalOutput,
    Map<String, Object> derivedAttributes,
    List<RuleTrace> ruleTraces,
    List<RuleTrace> finalRuleTraces,
    long totalDurationMicros
) {

    public EvaluationResult {
        reasonCodes = reasonCodes == null ? List.of() : List.copyOf(reasonCodes);
        matchedRules = matchedRules == null ? List.of() : List.copyOf(matchedRules);
        shadowMatchedRules = shadowMatchedRules == null ? List.of() : List.copyOf(shadowMatchedRules);
        finalOutput = finalOutput == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(finalOutput));
        derivedAttributes = derivedAttributes == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(derivedAttributes));
        ruleTraces = ruleTraces == null ? List.of() : List.copyOf(ruleTraces);
        finalRuleTraces = finalRuleTraces == null ? List.of() : List.copyOf(finalRuleTraces);
    }
}
