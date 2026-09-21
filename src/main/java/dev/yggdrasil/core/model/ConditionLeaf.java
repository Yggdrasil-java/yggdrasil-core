package dev.yggdrasil.core.model;

import dev.yggdrasil.core.model.operator.Operator;
import dev.yggdrasil.core.model.operator.ReferenceListOperator;

/**
 * Leaf condition comparing a fact field against either a literal {@code value}
 * or another fact/derived attribute referenced by {@code valueField} (optionally scaled
 * by {@code valueFactor}, e.g. {@code amount > counter.avg_30d * 3.0}).
 */
public record ConditionLeaf(
    String field,
    Operator operator,
    Object value,
    String valueField,
    Double valueFactor
) implements ConditionNode {

    public static ConditionLeaf of(String field, Operator operator, Object value) {
        return new ConditionLeaf(field, operator, value, null, null);
    }

    public static ConditionLeaf of(String field, Operator operator) {
        return new ConditionLeaf(field, operator, null, null, null);
    }

    public static ConditionLeaf comparingField(String field, Operator operator, String otherField) {
        return new ConditionLeaf(field, operator, null, otherField, null);
    }

    public static ConditionLeaf comparingField(String field, Operator operator, String otherField, double factor) {
        return new ConditionLeaf(field, operator, null, otherField, factor);
    }

    public static ConditionLeaf inList(String field, String listName) {
        return new ConditionLeaf(field, ReferenceListOperator.IN_LIST, listName, null, null);
    }

    public static ConditionLeaf notInList(String field, String listName) {
        return new ConditionLeaf(field, ReferenceListOperator.NOT_IN_LIST, listName, null, null);
    }

    public static ConditionLeaf prefixInList(String field, String listName) {
        return new ConditionLeaf(field, ReferenceListOperator.PREFIX_IN_LIST, listName, null, null);
    }

    public boolean usesFieldReference() {
        return valueField != null && !valueField.isBlank();
    }
}
