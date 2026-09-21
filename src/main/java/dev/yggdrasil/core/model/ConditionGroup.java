package dev.yggdrasil.core.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Composite node that combines child condition nodes using a {@link LogicalOperator}.
 */
public record ConditionGroup(
    LogicalOperator operator,
    List<ConditionNode> children
) implements ConditionNode {

    public ConditionGroup {
        children = children == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(children));
    }

    public static ConditionGroup and(ConditionNode... children) {
        return new ConditionGroup(LogicalOperator.AND, List.of(children));
    }

    public static ConditionGroup or(ConditionNode... children) {
        return new ConditionGroup(LogicalOperator.OR, List.of(children));
    }

    public static ConditionGroup not(ConditionNode child) {
        return new ConditionGroup(LogicalOperator.NOT, List.of(child));
    }
}
