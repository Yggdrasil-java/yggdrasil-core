package dev.yggdrasil.core.model.operator;

public enum NetworkGeolocationOperator implements Operator {
    IP_IN_CIDR(ExpectedValueKind.CIDR_OR_LIST),
    IP_NOT_IN_CIDR(ExpectedValueKind.CIDR_OR_LIST),
    GEO_DISTANCE_GREATER_THAN(ExpectedValueKind.GEOLOCATION_TARGET),
    GEO_WITHIN_RADIUS(ExpectedValueKind.GEOLOCATION_TARGET);

    private final ExpectedValueKind expectedValueKind;

    NetworkGeolocationOperator(ExpectedValueKind expectedValueKind) {
        this.expectedValueKind = expectedValueKind;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public OperatorCategory category() {
        return OperatorCategory.NETWORK_GEOLOCATION;
    }

    @Override
    public ExpectedValueKind expectedValueKind() {
        return expectedValueKind;
    }
}
