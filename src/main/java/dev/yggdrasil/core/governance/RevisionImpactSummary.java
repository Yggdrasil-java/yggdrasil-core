package dev.yggdrasil.core.governance;

import java.util.List;

/**
 * Operational impact summary produced during a revision comparison or pre-Go-Live review
 * (equivalent to IBM Safer Payments' pre-Go-Live impact assessment).
 */
public record RevisionImpactSummary(
    int totalChanges,
    int addedCount,
    int removedCount,
    int modifiedCount,
    List<List<String>> addedProfilingIndexes,
    List<List<String>> removedProfilingIndexes,
    List<String> addedReferenceLists,
    List<String> removedReferenceLists,
    boolean affectsLiveDecisions
) {
    public RevisionImpactSummary {
        addedProfilingIndexes = addedProfilingIndexes == null ? List.of() : List.copyOf(addedProfilingIndexes);
        removedProfilingIndexes = removedProfilingIndexes == null ? List.of() : List.copyOf(removedProfilingIndexes);
        addedReferenceLists = addedReferenceLists == null ? List.of() : List.copyOf(addedReferenceLists);
        removedReferenceLists = removedReferenceLists == null ? List.of() : List.copyOf(removedReferenceLists);
    }
}
