package dev.yggdrasil.core.model.operator;

public enum TemporalOperator implements Operator {
    BEFORE(ExpectedValueKind.SCALAR),
    AFTER(ExpectedValueKind.SCALAR),
    BETWEEN_DATES(ExpectedValueKind.DATE_RANGE),
    WITHIN_LAST(ExpectedValueKind.DURATION),
    OLDER_THAN(ExpectedValueKind.DURATION),
    TIME_OF_DAY_BETWEEN(ExpectedValueKind.TIME_OF_DAY_RANGE),
    DAY_OF_WEEK_IN(ExpectedValueKind.DAY_OF_WEEK_COLLECTION);

    private final ExpectedValueKind expectedValueKind;

    TemporalOperator(ExpectedValueKind expectedValueKind) {
        this.expectedValueKind = expectedValueKind;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public OperatorCategory category() {
        return OperatorCategory.TEMPORAL;
    }

    @Override
    public ExpectedValueKind expectedValueKind() {
        return expectedValueKind;
    }
}
