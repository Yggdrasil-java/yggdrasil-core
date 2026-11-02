package dev.yggdrasil.core.governance;

import java.util.List;

/**
 * Complete semantic difference report comparing a base {@link dev.yggdrasil.core.model.ModelRevision}
 * (nullable on initial deployment) against a target revision.
 */
public record RevisionDiffReport(
    String baseRevisionId,
    Integer baseVersion,
    String targetRevisionId,
    int targetVersion,
    String modelKey,
    boolean initialDeployment,
    boolean hasChanges,
    RevisionImpactSummary impactSummary,
    List<FieldChange> metadataChanges,
    List<RevisionSectionDiff> sections
) {
    public RevisionDiffReport {
        metadataChanges = metadataChanges == null ? List.of() : List.copyOf(metadataChanges);
        sections = sections == null ? List.of() : List.copyOf(sections);
    }
}
