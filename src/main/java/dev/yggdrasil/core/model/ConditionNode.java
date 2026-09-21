package dev.yggdrasil.core.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Node in a declarative condition tree.
 * Designed for direct JSON serialization and visual editing in a frontend rule builder.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = ConditionGroup.class, name = "GROUP"),
    @JsonSubTypes.Type(value = ConditionLeaf.class, name = "CONDITION")
})
public sealed interface ConditionNode permits ConditionGroup, ConditionLeaf {
}
