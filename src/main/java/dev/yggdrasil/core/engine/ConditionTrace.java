package dev.yggdrasil.core.engine;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Execution trace for a {@link dev.yggdrasil.core.model.ConditionNode}.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = GroupTrace.class, name = "GROUP"),
    @JsonSubTypes.Type(value = LeafTrace.class, name = "CONDITION")
})
public sealed interface ConditionTrace permits GroupTrace, LeafTrace {

    boolean matched();
}
