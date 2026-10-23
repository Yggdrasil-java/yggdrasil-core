package dev.yggdrasil.core.profiling;

import dev.yggdrasil.core.model.ConditionNode;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Declarative historical search query over recorded {@link EventRecord}s
 * (equivalent to Transaction/Message Search in IBM Safer Payments).
 * <p>
 * Reuses the exact same {@link ConditionNode} filter tree and all 47 operators used by rules,
 * and can compute inline {@code aggregations} (SUM, AVERAGE, MINIMUM, MAXIMUM, STANDARD_DEVIATION, DISTINCT_COUNT, etc.) and
 * {@code facetFields} counts in a single call alongside the paginated items.
 */
public record EventQuery(
    String mandatorId,
    Instant fromInclusive,
    Instant toInclusive,
    String actualLabel,
    ConditionNode filter,
    List<SearchAggregation> aggregations,
    List<String> facetFields,
    SortDirection sortDirection,
    int offset,
    int limit
) {

    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 10_000;

    public EventQuery {
        aggregations = aggregations == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(aggregations));
        facetFields = facetFields == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(facetFields));
        sortDirection = sortDirection == null ? SortDirection.DESCENDING : sortDirection;
        offset = Math.max(0, offset);
        if (limit <= 0) {
            limit = DEFAULT_LIMIT;
        } else if (limit > MAX_LIMIT) {
            limit = MAX_LIMIT;
        }
    }

    public static Builder builder(String mandatorId) {
        return new Builder(mandatorId);
    }

    public static final class Builder {
        private final String mandatorId;
        private Instant fromInclusive;
        private Instant toInclusive;
        private String actualLabel;
        private ConditionNode filter;
        private List<SearchAggregation> aggregations = List.of();
        private List<String> facetFields = List.of();
        private SortDirection sortDirection = SortDirection.DESCENDING;
        private int offset = 0;
        private int limit = DEFAULT_LIMIT;

        private Builder(String mandatorId) {
            this.mandatorId = mandatorId;
        }

        public Builder from(Instant fromInclusive) {
            this.fromInclusive = fromInclusive;
            return this;
        }

        public Builder to(Instant toInclusive) {
            this.toInclusive = toInclusive;
            return this;
        }

        public Builder between(Instant fromInclusive, Instant toInclusive) {
            this.fromInclusive = fromInclusive;
            this.toInclusive = toInclusive;
            return this;
        }

        public Builder last(Duration duration, Instant referenceTime) {
            Instant ref = referenceTime == null ? Instant.now() : referenceTime;
            this.fromInclusive = ref.minus(duration);
            this.toInclusive = ref;
            return this;
        }

        public Builder lastDays(long days, Instant referenceTime) {
            return last(Duration.ofDays(days), referenceTime);
        }

        public Builder lastMonths(long months, Instant referenceTime) {
            Instant ref = referenceTime == null ? Instant.now() : referenceTime;
            ZonedDateTime zdt = ref.atZone(ZoneOffset.UTC);
            this.fromInclusive = zdt.minusMonths(months).toInstant();
            this.toInclusive = ref;
            return this;
        }

        public Builder lastMonths(long months) {
            return lastMonths(months, Instant.now());
        }

        public Builder actualLabel(String actualLabel) {
            this.actualLabel = actualLabel;
            return this;
        }

        public Builder filter(ConditionNode filter) {
            this.filter = filter;
            return this;
        }

        public Builder aggregate(SearchAggregation... aggregations) {
            this.aggregations = List.of(aggregations);
            return this;
        }

        public Builder aggregations(List<SearchAggregation> aggregations) {
            this.aggregations = aggregations;
            return this;
        }

        public Builder facetBy(String... facetFields) {
            this.facetFields = List.of(facetFields);
            return this;
        }

        public Builder facetFields(List<String> facetFields) {
            this.facetFields = facetFields;
            return this;
        }

        public Builder sortDirection(SortDirection sortDirection) {
            this.sortDirection = sortDirection;
            return this;
        }

        public Builder offset(int offset) {
            this.offset = offset;
            return this;
        }

        public Builder limit(int limit) {
            this.limit = limit;
            return this;
        }

        public EventQuery build() {
            return new EventQuery(
                mandatorId, fromInclusive, toInclusive, actualLabel, filter,
                aggregations, facetFields, sortDirection, offset, limit
            );
        }
    }
}
