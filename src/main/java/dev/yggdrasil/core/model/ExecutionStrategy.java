package dev.yggdrasil.core.model;

/**
 * Controls how a {@link ModelRevision} evaluates its standard rules once a match is found.
 */
public enum ExecutionStrategy {
    /**
     * Stops evaluating after the first matching rule (ordered by highest priority first).
     */
    FIRST_MATCH,

    /**
     * Evaluates all enabled rules and merges their outputs in priority order
     * (higher-priority rule outputs are preserved on key conflict).
     */
    ALL_MATCHES
}
