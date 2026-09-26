package dev.yggdrasil.core.model.operator;

public enum TextOperator implements Operator {
    EQUALS_IGNORE_CASE(ExpectedValueKind.SCALAR),
    NOT_EQUALS_IGNORE_CASE(ExpectedValueKind.SCALAR),
    CONTAINS(ExpectedValueKind.SCALAR),
    NOT_CONTAINS(ExpectedValueKind.SCALAR),
    CONTAINS_IGNORE_CASE(ExpectedValueKind.SCALAR),
    STARTS_WITH(ExpectedValueKind.SCALAR),
    STARTS_WITH_IGNORE_CASE(ExpectedValueKind.SCALAR),
    ENDS_WITH(ExpectedValueKind.SCALAR),
    ENDS_WITH_IGNORE_CASE(ExpectedValueKind.SCALAR),
    MATCHES_REGEX(ExpectedValueKind.REGEX),
    NOT_MATCHES_REGEX(ExpectedValueKind.REGEX),
    FUZZY_MATCH(ExpectedValueKind.FUZZY_TARGET);

    private final ExpectedValueKind expectedValueKind;

    TextOperator(ExpectedValueKind expectedValueKind) {
        this.expectedValueKind = expectedValueKind;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public OperatorCategory category() {
        return OperatorCategory.TEXT;
    }

    @Override
    public ExpectedValueKind expectedValueKind() {
        return expectedValueKind;
    }
}
