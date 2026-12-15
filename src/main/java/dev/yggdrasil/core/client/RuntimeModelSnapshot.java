package dev.yggdrasil.core.client;

import dev.yggdrasil.core.masterdata.ReferenceList;
import dev.yggdrasil.core.model.ModelRevision;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Atomic runtime bundle published by the Yggdrasil Control Plane for a mandator and model key.
 * Contains the active Champion {@link ModelRevision} together with all applicable mandator and
 * global {@link ReferenceList} definitions so embedded clients can hot-swap without drift.
 */
public record RuntimeModelSnapshot(
    String mandatorId,
    String modelKey,
    ModelRevision champion,
    List<ReferenceList> referenceLists,
    Instant fetchedAt
) {
    public RuntimeModelSnapshot {
        Objects.requireNonNull(mandatorId, "mandatorId must not be null");
        Objects.requireNonNull(modelKey, "modelKey must not be null");
        Objects.requireNonNull(champion, "champion must not be null");
        referenceLists = referenceLists == null ? List.of() : List.copyOf(referenceLists);
        fetchedAt = fetchedAt == null ? Instant.now() : fetchedAt;
    }
}
