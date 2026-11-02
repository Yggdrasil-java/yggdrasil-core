package dev.yggdrasil.core.governance;

import dev.yggdrasil.core.model.ModelRevision;

/**
 * Outcome of promoting a Challenger revision to Champion.
 *
 * @param newChampion      the promoted revision now holding {@code CHAMPION} status
 * @param archivedChampion the previous Champion now holding {@code ARCHIVED} status (or {@code null} for first go-live)
 */
public record PromotionResult(
    ModelRevision newChampion,
    ModelRevision archivedChampion
) {
}
