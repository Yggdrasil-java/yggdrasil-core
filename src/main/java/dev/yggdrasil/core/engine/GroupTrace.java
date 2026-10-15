package dev.yggdrasil.core.engine;

import dev.yggdrasil.core.model.LogicalOperator;

import java.util.List;

/**
 * Execution trace of a {@link dev.yggdrasil.core.model.ConditionGroup}.
 */
public record GroupTrace(
    LogicalOperator operator,
    boolean matched,
    List<ConditionTrace> children
) implements ConditionTrace {

    public GroupTrace {
        children = children == null ? List.of() : List.copyOf(children);
    }
}
