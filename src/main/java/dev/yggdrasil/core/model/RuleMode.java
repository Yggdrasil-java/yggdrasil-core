package dev.yggdrasil.core.model;

/**
 * Operational mode of a {@link Rule} (inspired by IBM Safer Payments shadow/live rule testing).
 */
public enum RuleMode {
    /**
     * Evaluates normally and contributes to score, decision, reason codes, and output.
     */
    ACTIVE,

    /**
     * Evaluates in silent/observation mode: appears in traces, {@code shadowMatchedRules},
     * and simulation hit metrics, but never alters score, decision, reason codes, or output.
     */
    SHADOW,

    /**
     * Skipped completely during evaluation.
     */
    DISABLED
}
