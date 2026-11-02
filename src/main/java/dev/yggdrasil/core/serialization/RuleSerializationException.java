package dev.yggdrasil.core.serialization;

/**
 * Unchecked exception thrown when serializing or deserializing rule definitions or facts fails.
 */
public class RuleSerializationException extends RuntimeException {

    public RuleSerializationException(String message, Throwable cause) {
        super(message, cause);
    }
}
