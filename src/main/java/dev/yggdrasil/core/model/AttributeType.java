package dev.yggdrasil.core.model;

import dev.yggdrasil.core.model.operator.CollectionOperator;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.operator.NetworkGeolocationOperator;
import dev.yggdrasil.core.model.operator.NullabilityOperator;
import dev.yggdrasil.core.model.operator.Operator;
import dev.yggdrasil.core.model.operator.ReferenceListOperator;
import dev.yggdrasil.core.model.operator.TemporalOperator;
import dev.yggdrasil.core.model.operator.TextOperator;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Data type of an attribute declared in a {@link ModelRevision}'s schema catalog.
 * Drives frontend rule-builder autocomplete and operator filtering.
 */
public enum AttributeType {
    STRING(Set.of(
        ComparisonOperator.EQUALS, ComparisonOperator.NOT_EQUALS,
        TextOperator.EQUALS_IGNORE_CASE, TextOperator.NOT_EQUALS_IGNORE_CASE,
        TextOperator.CONTAINS, TextOperator.NOT_CONTAINS, TextOperator.CONTAINS_IGNORE_CASE,
        TextOperator.STARTS_WITH, TextOperator.STARTS_WITH_IGNORE_CASE,
        TextOperator.ENDS_WITH, TextOperator.ENDS_WITH_IGNORE_CASE,
        TextOperator.MATCHES_REGEX, TextOperator.NOT_MATCHES_REGEX,
        TextOperator.FUZZY_MATCH,
        CollectionOperator.IN, CollectionOperator.NOT_IN,
        ReferenceListOperator.IN_LIST, ReferenceListOperator.NOT_IN_LIST,
        ReferenceListOperator.PREFIX_IN_LIST, ReferenceListOperator.PREFIX_NOT_IN_LIST,
        NetworkGeolocationOperator.IP_IN_CIDR, NetworkGeolocationOperator.IP_NOT_IN_CIDR,
        NullabilityOperator.IS_NULL, NullabilityOperator.IS_NOT_NULL,
        NullabilityOperator.IS_BLANK, NullabilityOperator.IS_NOT_BLANK
    )),
    NUMBER(Set.of(
        ComparisonOperator.EQUALS, ComparisonOperator.NOT_EQUALS,
        ComparisonOperator.GREATER_THAN, ComparisonOperator.GREATER_THAN_OR_EQUALS,
        ComparisonOperator.LESS_THAN, ComparisonOperator.LESS_THAN_OR_EQUALS,
        ComparisonOperator.BETWEEN, ComparisonOperator.NOT_BETWEEN,
        ComparisonOperator.IS_MULTIPLE_OF,
        CollectionOperator.IN, CollectionOperator.NOT_IN,
        NullabilityOperator.IS_NULL, NullabilityOperator.IS_NOT_NULL
    )),
    BOOLEAN(Set.of(
        ComparisonOperator.EQUALS, ComparisonOperator.NOT_EQUALS,
        NullabilityOperator.IS_NULL, NullabilityOperator.IS_NOT_NULL
    )),
    DATE(Set.of(
        ComparisonOperator.EQUALS, ComparisonOperator.NOT_EQUALS,
        TemporalOperator.BEFORE, TemporalOperator.AFTER, TemporalOperator.BETWEEN_DATES,
        TemporalOperator.WITHIN_LAST, TemporalOperator.OLDER_THAN,
        TemporalOperator.TIME_OF_DAY_BETWEEN, TemporalOperator.DAY_OF_WEEK_IN,
        NullabilityOperator.IS_NULL, NullabilityOperator.IS_NOT_NULL
    )),
    LIST(Set.of(
        TextOperator.CONTAINS, TextOperator.NOT_CONTAINS,
        CollectionOperator.CONTAINS_ANY, CollectionOperator.CONTAINS_ALL, CollectionOperator.DISJOINT,
        NullabilityOperator.IS_EMPTY, NullabilityOperator.IS_NOT_EMPTY,
        NullabilityOperator.IS_NULL, NullabilityOperator.IS_NOT_NULL
    )),
    IP_ADDRESS(Set.of(
        ComparisonOperator.EQUALS, ComparisonOperator.NOT_EQUALS,
        NetworkGeolocationOperator.IP_IN_CIDR, NetworkGeolocationOperator.IP_NOT_IN_CIDR,
        CollectionOperator.IN, CollectionOperator.NOT_IN,
        ReferenceListOperator.IN_LIST, ReferenceListOperator.NOT_IN_LIST,
        NullabilityOperator.IS_NULL, NullabilityOperator.IS_NOT_NULL
    )),
    GEOLOCATION(Set.of(
        NetworkGeolocationOperator.GEO_DISTANCE_GREATER_THAN, NetworkGeolocationOperator.GEO_WITHIN_RADIUS,
        NullabilityOperator.IS_NULL, NullabilityOperator.IS_NOT_NULL
    )),
    OBJECT(Set.of(
        NullabilityOperator.IS_NULL, NullabilityOperator.IS_NOT_NULL,
        NullabilityOperator.IS_EMPTY, NullabilityOperator.IS_NOT_EMPTY
    ));

    private final Set<Operator> supportedOperators;

    AttributeType(Set<Operator> supportedOperators) {
        this.supportedOperators = Collections.unmodifiableSet(new LinkedHashSet<>(
            List.copyOf(supportedOperators)
        ));
    }

    public Set<Operator> supportedOperators() {
        return supportedOperators;
    }
}
