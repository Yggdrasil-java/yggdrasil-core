package dev.yggdrasil.core.model;

/**
 * Defines how a matching rule's {@code score} updates the accumulated evaluation score.
 */
public enum ScoreMode {
    /** Adds the rule score to the running total. */
    ADD,
    /** Replaces the running score with the rule score. */
    SET,
    /** Keeps the greater of the running score and the rule score. */
    MAXIMUM
}
