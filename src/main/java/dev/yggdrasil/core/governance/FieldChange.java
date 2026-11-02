package dev.yggdrasil.core.governance;

/**
 * Single property-level difference showing the value in the base revision versus the target revision.
 */
public record FieldChange(
    String fieldName,
    Object beforeValue,
    Object afterValue
) {
}
