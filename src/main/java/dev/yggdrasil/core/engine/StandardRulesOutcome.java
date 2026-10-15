package dev.yggdrasil.core.engine;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Aggregated intermediate outcome produced by evaluating all standard rules in a revision.
 */
record StandardRulesOutcome(
    double score,
    String decision,
    List<MatchedRule> matchedRules,
    List<MatchedRule> shadowMatchedRules,
    Set<String> reasonCodes,
    Map<String, Object> output,
    List<RuleTrace> traces
) {
}
