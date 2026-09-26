package dev.yggdrasil.core.model.operator;

public enum CollectionOperator implements Operator {
    IN(ExpectedValueKind.COLLECTION),
    NOT_IN(ExpectedValueKind.COLLECTION),
    CONTAINS_ANY(ExpectedValueKind.COLLECTION),
    CONTAINS_ALL(ExpectedValueKind.COLLECTION),
    DISJOINT(ExpectedValueKind.COLLECTION);

    private final ExpectedValueKind expectedValueKind;

    CollectionOperator(ExpectedValueKind expectedValueKind) {
        this.expectedValueKind = expectedValueKind;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public OperatorCategory category() {
        return OperatorCategory.COLLECTION;
    }

    @Override
    public ExpectedValueKind expectedValueKind() {
        return expectedValueKind;
    }
}
