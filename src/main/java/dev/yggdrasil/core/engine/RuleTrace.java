package dev.yggdrasil.core.engine;

import dev.yggdrasil.core.model.RuleMode;

/**
 * Detailed trace of a single rule's evaluation within a {@link dev.yggdrasil.core.model.ModelRevision}.
 */
public record RuleTrace(
    String ruleId,
    String ruleName,
    int priority,
    RuleMode mode,
    boolean skipped,
    boolean matched,
    ConditionTrace conditionTrace,
    long durationMicros
) {

    public boolean enabled() {
        return mode != RuleMode.DISABLED;
    }

    public boolean isShadow() {
        return mode == RuleMode.SHADOW;
    }
}
