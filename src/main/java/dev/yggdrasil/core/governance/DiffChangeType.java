package dev.yggdrasil.core.governance;

/**
 * Classification of a structural difference between two {@link dev.yggdrasil.core.model.ModelRevision}s.
 */
public enum DiffChangeType {
    ADDED,
    REMOVED,
    MODIFIED,
    UNCHANGED
}
