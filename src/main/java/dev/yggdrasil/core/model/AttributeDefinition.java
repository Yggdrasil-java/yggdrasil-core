package dev.yggdrasil.core.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Schema metadata for an input fact attribute expected by a {@link ModelRevision}.
 * Allows UI rule builders to provide field autocomplete, type validation, and operator filtering.
 */
public record AttributeDefinition(
    String name,
    String label,
    AttributeType type,
    String description,
    boolean required,
    List<String> allowedValues
) {

    public AttributeDefinition {
        allowedValues = allowedValues == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(allowedValues));
    }

    public static AttributeDefinition of(String name, String label, AttributeType type) {
        return new AttributeDefinition(name, label, type, null, false, List.of());
    }

    public static AttributeDefinition required(String name, String label, AttributeType type) {
        return new AttributeDefinition(name, label, type, null, true, List.of());
    }

    public static AttributeDefinition enumerated(String name, String label, List<String> allowedValues) {
        return new AttributeDefinition(name, label, AttributeType.STRING, null, false, allowedValues);
    }
}
