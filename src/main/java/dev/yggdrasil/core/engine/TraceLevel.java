package dev.yggdrasil.core.engine;

/**
 * Controls how much execution trace detail is captured during rule evaluation.
 */
public enum TraceLevel {
    /**
     * Records a trace for every rule (matched, unmatched, and skipped) including full condition trees.
     * Ideal for UI playgrounds, debugging, and simulation inspection.
     */
    FULL,

    /**
     * Uses the zero-allocation fast path for non-matching rules and captures condition traces
     * only for rules that matched. Good balance of auditability and throughput.
     */
    MATCHED_ONLY,

    /**
     * Disables per-rule and per-condition trace allocations completely for maximum throughput
     * and minimal GC pressure in high-volume production traffic.
     */
    NONE
}
