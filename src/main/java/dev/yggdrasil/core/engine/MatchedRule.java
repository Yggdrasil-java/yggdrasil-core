package dev.yggdrasil.core.engine;

import dev.yggdrasil.core.model.ScoreMode;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Summary of a rule or final rule that matched during evaluation.
 */
public record MatchedRule(
    String ruleId,
    String ruleName,
    int priority,
    Double score,
    ScoreMode scoreMode,
    String decision,
    List<String> reasonCodes,
    Map<String, Object> output
) {

    public MatchedRule {
        reasonCodes = reasonCodes == null ? List.of() : List.copyOf(reasonCodes);
        output = output == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(output));
    }
}
