package dev.yggdrasil.core.governance;

import dev.yggdrasil.core.validation.ValidationError;

import java.util.List;

/**
 * Thrown when a Champion/Challenger lifecycle rule is violated (e.g. editing an immutable Champion
 * or promoting an invalid Challenger).
 */
public class RevisionGovernanceException extends RuntimeException {

    private final List<ValidationError> validationErrors;

    public RevisionGovernanceException(String message) {
        super(message);
        this.validationErrors = List.of();
    }

    public RevisionGovernanceException(String message, List<ValidationError> validationErrors) {
        super(message);
        this.validationErrors = validationErrors == null ? List.of() : List.copyOf(validationErrors);
    }

    public List<ValidationError> validationErrors() {
        return validationErrors;
    }
}
