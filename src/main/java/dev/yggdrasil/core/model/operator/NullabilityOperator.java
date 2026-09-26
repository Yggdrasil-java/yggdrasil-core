package dev.yggdrasil.core.model.operator;

public enum NullabilityOperator implements Operator {
    IS_NULL,
    IS_NOT_NULL,
    IS_BLANK,
    IS_NOT_BLANK,
    IS_EMPTY,
    IS_NOT_EMPTY;

    @Override
    public String code() {
        return name();
    }

    @Override
    public OperatorCategory category() {
        return OperatorCategory.NULLABILITY;
    }

    @Override
    public ExpectedValueKind expectedValueKind() {
        return ExpectedValueKind.NONE;
    }
}
