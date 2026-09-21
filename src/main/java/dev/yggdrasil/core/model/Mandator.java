package dev.yggdrasil.core.model;

/**
 * Isolated domain or tenant (equivalent to a Mandator in IBM Safer Payments).
 * Each plugged-in application or product line can run as its own Mandator with
 * independent revisions, masterdata lists, counters, precedents, rules, and
 * optional 4-eyes dual-control promotion governance.
 */
public record Mandator(
    String id,
    String name,
    String description,
    boolean active,
    boolean dualControlEnabled
) {
    public Mandator(String id, String name, String description, boolean active) {
        this(id, name, description, active, false);
    }
}
