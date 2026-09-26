package dev.yggdrasil.core.model.operator;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.List;

/**
 * Sealed contract implemented by category-specific operator enums.
 * Serializes as a flat operator code string in JSON (e.g. {@code "GREATER_THAN"})
 * while keeping each operator domain modular and self-describing.
 */
public sealed interface Operator permits
    ComparisonOperator,
    TextOperator,
    CollectionOperator,
    ReferenceListOperator,
    TemporalOperator,
    NetworkGeolocationOperator,
    NullabilityOperator {

    @JsonValue
    String code();

    OperatorCategory category();

    ExpectedValueKind expectedValueKind();

    default boolean requiresValue() {
        return expectedValueKind() != ExpectedValueKind.NONE;
    }

    default boolean isRangeOperator() {
        ExpectedValueKind kind = expectedValueKind();
        return kind == ExpectedValueKind.RANGE
            || kind == ExpectedValueKind.DATE_RANGE
            || kind == ExpectedValueKind.TIME_OF_DAY_RANGE;
    }

    static List<Operator> all() {
        return OperatorCatalog.ALL;
    }

    @JsonCreator
    static Operator fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        Operator operator = OperatorCatalog.BY_CODE.get(code.trim());
        if (operator == null) {
            throw new IllegalArgumentException("Unknown operator code: " + code);
        }
        return operator;
    }
}
