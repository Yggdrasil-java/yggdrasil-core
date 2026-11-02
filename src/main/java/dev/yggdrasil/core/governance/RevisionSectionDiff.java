package dev.yggdrasil.core.governance;

import java.util.List;

/**
 * Aggregated structural differences for a single section of a {@link dev.yggdrasil.core.model.ModelRevision}
 * (for example: {@code rules}, {@code finalRules}, {@code counters}, {@code precedents}, {@code attributes}, {@code decisions}).
 */
public record RevisionSectionDiff(
    String sectionName,
    int addedCount,
    int removedCount,
    int modifiedCount,
    int unchangedCount,
    List<RevisionEntryDiff> entries
) {
    public RevisionSectionDiff {
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    public boolean hasChanges() {
        return addedCount > 0 || removedCount > 0 || modifiedCount > 0;
    }
}
