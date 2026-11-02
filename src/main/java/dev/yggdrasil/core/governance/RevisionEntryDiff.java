package dev.yggdrasil.core.governance;

import java.util.List;

/**
 * Semantic difference for a single keyed model element (rule, final rule, counter, precedent, attribute, or decision).
 */
public record RevisionEntryDiff(
    String itemId,
    String itemName,
    DiffChangeType changeType,
    List<FieldChange> fieldChanges,
    Object beforeSnapshot,
    Object afterSnapshot
) {
    public RevisionEntryDiff {
        fieldChanges = fieldChanges == null ? List.of() : List.copyOf(fieldChanges);
    }
}
