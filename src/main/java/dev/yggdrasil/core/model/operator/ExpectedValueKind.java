package dev.yggdrasil.core.model.operator;

/**
 * Describes the expected shape of the right-hand comparison value for an {@link Operator},
 * driving both {@code ModelRevisionValidator} and UI input widgets.
 */
public enum ExpectedValueKind {
    NONE,
    SCALAR,
    NON_ZERO_NUMBER,
    RANGE,
    DATE_RANGE,
    TIME_OF_DAY_RANGE,
    COLLECTION,
    DAY_OF_WEEK_COLLECTION,
    REGEX,
    FUZZY_TARGET,
    REFERENCE_LIST_NAME,
    DURATION,
    CIDR_OR_LIST,
    GEOLOCATION_TARGET
}
