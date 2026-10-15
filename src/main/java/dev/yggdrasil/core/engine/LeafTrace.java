package dev.yggdrasil.core.engine;

import dev.yggdrasil.core.model.operator.Operator;

/**
 * Execution trace of a {@link dev.yggdrasil.core.model.ConditionLeaf}, capturing both
 * the resolved fact value and expected value (and optional {@code valueField} reference)
 * for debugging and UI simulation.
 */
public record LeafTrace(
    String field,
    Operator operator,
    Object actualValue,
    Object expectedValue,
    String valueField,
    boolean matched
) implements ConditionTrace {
}
