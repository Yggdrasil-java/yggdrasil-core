package dev.yggdrasil.core.governance;

import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.RevisionStatus;
import dev.yggdrasil.core.validation.ModelRevisionValidator;
import dev.yggdrasil.core.validation.ValidationResult;

import java.util.Objects;

/**
 * Enforces IBM Safer Payments-style Champion/Challenger lifecycle governance:
 * <ul>
 *   <li>Only {@link RevisionStatus#CHALLENGER} revisions may be edited.</li>
 *   <li>Under 4-eyes dual-control, a valid Challenger moves to {@link RevisionStatus#PENDING_APPROVAL}
 *       until approved (becoming {@link RevisionStatus#CHAMPION}) or rejected back to {@link RevisionStatus#CHALLENGER}.</li>
 *   <li>Promotion validates the candidate before switching it to {@link RevisionStatus#CHAMPION}
 *       and archiving the previous Champion.</li>
 * </ul>
 */
public final class RevisionManager {

    private final ModelRevisionValidator validator;

    public RevisionManager() {
        this(new ModelRevisionValidator());
    }

    public RevisionManager(ModelRevisionValidator validator) {
        this.validator = Objects.requireNonNull(validator, "validator must not be null");
    }

    /**
     * Clones an existing revision into a new editable {@link RevisionStatus#CHALLENGER}.
     */
    public ModelRevision createChallengerFrom(ModelRevision source, String newRevisionId, int newVersion) {
        Objects.requireNonNull(source, "source revision must not be null");
        if (newRevisionId == null || newRevisionId.isBlank()) {
            throw new RevisionGovernanceException("New Challenger revision id must not be blank");
        }
        if (newVersion < 1) {
            throw new RevisionGovernanceException("New Challenger version must be >= 1");
        }
        return new ModelRevision(
            newRevisionId,
            source.mandatorId(),
            source.key(),
            source.name(),
            source.description(),
            newVersion,
            RevisionStatus.CHALLENGER,
            source.executionStrategy(),
            source.attributes(),
            source.decisions(),
            source.defaultDecision(),
            source.counters(),
            source.precedents(),
            source.rules(),
            source.finalRules(),
            source.defaultOutput()
        );
    }

    /**
     * Ensures that a revision is editable ({@link RevisionStatus#CHALLENGER}).
     */
    public void assertEditable(ModelRevision revision) {
        Objects.requireNonNull(revision, "revision must not be null");
        if (revision.status() != RevisionStatus.CHALLENGER) {
            throw new RevisionGovernanceException(
                "Revision '" + revision.id() + "' has status " + revision.status()
                    + " and is immutable. Clone it into a CHALLENGER to make changes."
            );
        }
    }

    /**
     * Validates a {@link RevisionStatus#CHALLENGER} and freezes it in {@link RevisionStatus#PENDING_APPROVAL}
     * for 4-eyes dual-control review.
     */
    public ModelRevision submitForApproval(ModelRevision challenger) {
        Objects.requireNonNull(challenger, "challenger must not be null");
        if (challenger.status() != RevisionStatus.CHALLENGER) {
            throw new RevisionGovernanceException(
                "Only CHALLENGER revisions can be submitted for approval; got " + challenger.status()
            );
        }
        validateOrThrow(challenger);
        return challenger.withStatus(RevisionStatus.PENDING_APPROVAL);
    }

    /**
     * Rejects a {@link RevisionStatus#PENDING_APPROVAL} revision, returning it to editable {@link RevisionStatus#CHALLENGER}.
     */
    public ModelRevision rejectApproval(ModelRevision pendingRevision) {
        Objects.requireNonNull(pendingRevision, "pendingRevision must not be null");
        if (pendingRevision.status() != RevisionStatus.PENDING_APPROVAL) {
            throw new RevisionGovernanceException(
                "Only PENDING_APPROVAL revisions can be rejected; got " + pendingRevision.status()
            );
        }
        return pendingRevision.withStatus(RevisionStatus.CHALLENGER);
    }

    /**
     * Validates and promotes a {@link RevisionStatus#CHALLENGER} or {@link RevisionStatus#PENDING_APPROVAL}
     * candidate to {@link RevisionStatus#CHAMPION}, archiving {@code currentChampion} if provided.
     */
    public PromotionResult promoteChallenger(ModelRevision challenger, ModelRevision currentChampion) {
        Objects.requireNonNull(challenger, "challenger must not be null");

        if (challenger.status() != RevisionStatus.CHALLENGER && challenger.status() != RevisionStatus.PENDING_APPROVAL) {
            throw new RevisionGovernanceException(
                "Only CHALLENGER or PENDING_APPROVAL revisions can be promoted; got " + challenger.status()
            );
        }

        if (currentChampion != null) {
            if (currentChampion.status() != RevisionStatus.CHAMPION) {
                throw new RevisionGovernanceException(
                    "Expected currentChampion to have status CHAMPION; got " + currentChampion.status()
                );
            }
            if (!Objects.equals(challenger.mandatorId(), currentChampion.mandatorId())
                || !Objects.equals(challenger.key(), currentChampion.key())) {
                throw new RevisionGovernanceException(
                    "Challenger and currentChampion must belong to the same mandatorId and key"
                );
            }
        }

        validateOrThrow(challenger);

        ModelRevision newChampion = challenger.withStatus(RevisionStatus.CHAMPION);
        ModelRevision archived = currentChampion == null ? null : currentChampion.withStatus(RevisionStatus.ARCHIVED);
        return new PromotionResult(newChampion, archived);
    }

    private void validateOrThrow(ModelRevision candidate) {
        ValidationResult validation = validator.validate(candidate);
        if (!validation.isValid()) {
            throw new RevisionGovernanceException(
                "Cannot promote invalid Challenger revision '" + candidate.id() + "' ("
                    + validation.errors().size() + " validation error(s))",
                validation.errors()
            );
        }
    }
}
