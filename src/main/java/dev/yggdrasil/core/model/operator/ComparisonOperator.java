package dev.yggdrasil.core.model.operator;

public enum ComparisonOperator implements Operator {
    EQUALS(ExpectedValueKind.SCALAR),
    NOT_EQUALS(ExpectedValueKind.SCALAR),
    GREATER_THAN(ExpectedValueKind.SCALAR),
    GREATER_THAN_OR_EQUALS(ExpectedValueKind.SCALAR),
    LESS_THAN(ExpectedValueKind.SCALAR),
    LESS_THAN_OR_EQUALS(ExpectedValueKind.SCALAR),
    BETWEEN(ExpectedValueKind.RANGE),
    NOT_BETWEEN(ExpectedValueKind.RANGE),
    IS_MULTIPLE_OF(ExpectedValueKind.NON_ZERO_NUMBER);

    private final ExpectedValueKind expectedValueKind;

    ComparisonOperator(ExpectedValueKind expectedValueKind) {
        this.expectedValueKind = expectedValueKind;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public OperatorCategory category() {
        return OperatorCategory.COMPARISON;
    }

    @Override
    public ExpectedValueKind expectedValueKind() {
        return expectedValueKind;
    }
}
