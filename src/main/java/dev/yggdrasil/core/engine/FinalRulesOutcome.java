package dev.yggdrasil.core.engine;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Outcome produced by evaluating final decision rules after standard scoring completes.
 */
record FinalRulesOutcome(
    String decision,
    MatchedRule matchedFinalRule,
    Set<String> reasonCodes,
    Map<String, Object> output,
    List<RuleTrace> traces
) {
}
