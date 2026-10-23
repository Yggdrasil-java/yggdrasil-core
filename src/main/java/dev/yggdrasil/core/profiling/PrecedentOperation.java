package dev.yggdrasil.core.profiling;

/**
 * Operation performed by a {@link PrecedentDefinition} against the most recent prior event
 * sharing the same entity index.
 */
public enum PrecedentOperation {
    /** Returns the value of {@code targetField} from the previous event. */
    PREVIOUS_VALUE,
    /** Returns elapsed seconds between the previous event and the current event. */
    SECONDS_SINCE_PREVIOUS,
    /** Returns {@code true} if a previous event exists and its {@code targetField} differs from the current event. */
    CHANGED_FROM_PREVIOUS,
    /** Returns great-circle Haversine distance in kilometers between the previous and current {@code targetField} coordinates. */
    GEO_DISTANCE_KILOMETERS,
    /** Returns implied travel speed in kilometers per hour between the previous and current {@code targetField} coordinates. */
    GEO_SPEED_KILOMETERS_PER_HOUR;

    public boolean requiresTargetField() {
        return this != SECONDS_SINCE_PREVIOUS;
    }
}
