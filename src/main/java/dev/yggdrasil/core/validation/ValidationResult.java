package dev.yggdrasil.core.validation;

import java.util.List;

/**
 * Result of validating a {@link dev.yggdrasil.core.model.ModelRevision}.
 */
public record ValidationResult(
    List<ValidationError> errors
) {

    public ValidationResult {
        errors = errors == null ? List.of() : List.copyOf(errors);
    }

    public static ValidationResult valid() {
        return new ValidationResult(List.of());
    }

    public boolean isValid() {
        return errors.isEmpty();
    }
}
