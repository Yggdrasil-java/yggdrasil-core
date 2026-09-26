package dev.yggdrasil.core.model.operator;

public enum ReferenceListOperator implements Operator {
    IN_LIST(ExpectedValueKind.REFERENCE_LIST_NAME),
    NOT_IN_LIST(ExpectedValueKind.REFERENCE_LIST_NAME),
    PREFIX_IN_LIST(ExpectedValueKind.REFERENCE_LIST_NAME),
    PREFIX_NOT_IN_LIST(ExpectedValueKind.REFERENCE_LIST_NAME);

    private final ExpectedValueKind expectedValueKind;

    ReferenceListOperator(ExpectedValueKind expectedValueKind) {
        this.expectedValueKind = expectedValueKind;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public OperatorCategory category() {
        return OperatorCategory.REFERENCE_LIST;
    }

    @Override
    public ExpectedValueKind expectedValueKind() {
        return expectedValueKind;
    }
}
