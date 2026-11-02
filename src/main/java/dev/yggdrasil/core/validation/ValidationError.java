package dev.yggdrasil.core.validation;

/**
 * Single structural or semantic validation error within a {@link dev.yggdrasil.core.model.ModelRevision}.
 */
public record ValidationError(
    String path,
    String message
) {
}
