package dev.yggdrasil.core.model;

/**
 * Governance lifecycle status of a {@link ModelRevision} (Champion / Challenger workflow).
 */
public enum RevisionStatus {
    /**
     * Active immutable revision serving live production decisions.
     */
    CHAMPION,

    /**
     * Editable candidate revision that can be tested and back-tested in simulation
     * before being promoted to Champion.
     */
    CHALLENGER,

    /**
     * Frozen candidate revision awaiting independent 4-eyes approval from a different
     * {@code APPROVER} or {@code ADMIN} before becoming Champion.
     */
    PENDING_APPROVAL,

    /**
     * Previous Champion or superseded Challenger preserved for audit and rollback.
     */
    ARCHIVED
}
