package dev.yggdrasil.core.model;

import java.util.List;

/**
 * Configurable decision outcome with a numeric severity used for conflict resolution
 * when multiple rules fire (higher severity takes precedence).
 */
public record DecisionDefinition(
    String code,
    String label,
    int severity,
    String color
) {

    /**
     * Ready-to-use decision catalog inspired by real-time payment fraud prevention.
     */
    public static List<DecisionDefinition> fraudDefaults() {
        return List.of(
            new DecisionDefinition("APPROVE", "Approve", 0, "#22c55e"),
            new DecisionDefinition("CHALLENGE", "Challenge (Step-up Auth)", 50, "#f59e0b"),
            new DecisionDefinition("REVIEW", "Manual Review / Alert", 75, "#f97316"),
            new DecisionDefinition("DECLINE", "Decline / Block", 100, "#ef4444")
        );
    }
}
