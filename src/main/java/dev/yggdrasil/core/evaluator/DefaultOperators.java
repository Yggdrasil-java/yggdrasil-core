package dev.yggdrasil.core.evaluator;

import dev.yggdrasil.core.concurrency.BoundedConcurrentCache;
import dev.yggdrasil.core.model.operator.CollectionOperator;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.operator.NetworkGeolocationOperator;
import dev.yggdrasil.core.model.operator.NullabilityOperator;
import dev.yggdrasil.core.model.operator.Operator;
import dev.yggdrasil.core.model.operator.ReferenceListOperator;
import dev.yggdrasil.core.model.operator.TemporalOperator;
import dev.yggdrasil.core.model.operator.TextOperator;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Built-in operator evaluation implementations covering equality, numeric/range checks,
 * text & fuzzy matching, collections, masterdata lists, ISO-8601 temporal windows,
 * IPv4/IPv6 CIDR ranges, and Haversine geolocation distance.
 */
public final class DefaultOperators {

    private static final int MAX_REGEX_CACHE_SIZE = 512;

    private static final BoundedConcurrentCache<String, Pattern> REGEX_CACHE =
        new BoundedConcurrentCache<>(MAX_REGEX_CACHE_SIZE);

    private DefaultOperators() {
    }

    public static Map<Operator, OperatorEvaluator> createDefaults() {
        Map<Operator, OperatorEvaluator> map = new HashMap<>(64);

        // Comparison & ordering
        map.put(ComparisonOperator.EQUALS, (actual, expected, ctx) -> valuesEqual(actual, expected));
        map.put(ComparisonOperator.NOT_EQUALS, (actual, expected, ctx) -> !valuesEqual(actual, expected));

        map.put(ComparisonOperator.GREATER_THAN, (actual, expected, ctx) -> {
            OptionalInt cmp = compare(actual, expected);
            return cmp.isPresent() && cmp.getAsInt() > 0;
        });
        map.put(ComparisonOperator.GREATER_THAN_OR_EQUALS, (actual, expected, ctx) -> {
            OptionalInt cmp = compare(actual, expected);
            return cmp.isPresent() && cmp.getAsInt() >= 0;
        });
        map.put(ComparisonOperator.LESS_THAN, (actual, expected, ctx) -> {
            OptionalInt cmp = compare(actual, expected);
            return cmp.isPresent() && cmp.getAsInt() < 0;
        });
        map.put(ComparisonOperator.LESS_THAN_OR_EQUALS, (actual, expected, ctx) -> {
            OptionalInt cmp = compare(actual, expected);
            return cmp.isPresent() && cmp.getAsInt() <= 0;
        });

        map.put(ComparisonOperator.BETWEEN, (actual, expected, ctx) -> evaluateBetween(actual, expected));
        map.put(ComparisonOperator.NOT_BETWEEN, (actual, expected, ctx) -> evaluateNotBetween(actual, expected));
        map.put(ComparisonOperator.IS_MULTIPLE_OF, (actual, expected, ctx) -> evaluateMultipleOf(actual, expected));

        // Text
        map.put(TextOperator.EQUALS_IGNORE_CASE, (actual, expected, ctx) -> TextOperators.equalsIgnoreCase(actual, expected));
        map.put(TextOperator.NOT_EQUALS_IGNORE_CASE, (actual, expected, ctx) -> !TextOperators.equalsIgnoreCase(actual, expected));
        map.put(TextOperator.CONTAINS, (actual, expected, ctx) -> evaluateContains(actual, expected));
        map.put(TextOperator.NOT_CONTAINS, (actual, expected, ctx) -> !evaluateContains(actual, expected));
        map.put(TextOperator.CONTAINS_IGNORE_CASE, (actual, expected, ctx) -> TextOperators.containsIgnoreCase(actual, expected));

        map.put(TextOperator.STARTS_WITH, (actual, expected, ctx) ->
            actual instanceof CharSequence a && expected instanceof CharSequence e
                && a.toString().startsWith(e.toString()));
        map.put(TextOperator.STARTS_WITH_IGNORE_CASE, (actual, expected, ctx) -> TextOperators.startsWithIgnoreCase(actual, expected));
        map.put(TextOperator.ENDS_WITH, (actual, expected, ctx) ->
            actual instanceof CharSequence a && expected instanceof CharSequence e
                && a.toString().endsWith(e.toString()));
        map.put(TextOperator.ENDS_WITH_IGNORE_CASE, (actual, expected, ctx) -> TextOperators.endsWithIgnoreCase(actual, expected));

        map.put(TextOperator.MATCHES_REGEX, (actual, expected, ctx) -> evaluateRegex(actual, expected));
        map.put(TextOperator.NOT_MATCHES_REGEX, (actual, expected, ctx) -> actual != null && !evaluateRegex(actual, expected));
        map.put(TextOperator.FUZZY_MATCH, (actual, expected, ctx) -> TextOperators.fuzzyMatch(actual, expected));

        // Collections & sets
        map.put(CollectionOperator.IN, (actual, expected, ctx) -> evaluateIn(actual, expected));
        map.put(CollectionOperator.NOT_IN, (actual, expected, ctx) -> !evaluateIn(actual, expected));
        map.put(CollectionOperator.CONTAINS_ANY, (actual, expected, ctx) -> evaluateContainsAny(actual, expected));
        map.put(CollectionOperator.CONTAINS_ALL, (actual, expected, ctx) -> evaluateContainsAll(actual, expected));
        map.put(CollectionOperator.DISJOINT, (actual, expected, ctx) -> evaluateDisjoint(actual, expected));

        // Masterdata reference lists
        map.put(ReferenceListOperator.IN_LIST, DefaultOperators::evaluateInList);
        map.put(ReferenceListOperator.NOT_IN_LIST, (actual, expected, ctx) -> !evaluateInList(actual, expected, ctx));
        map.put(ReferenceListOperator.PREFIX_IN_LIST, DefaultOperators::evaluatePrefixInList);
        map.put(ReferenceListOperator.PREFIX_NOT_IN_LIST, (actual, expected, ctx) -> !evaluatePrefixInList(actual, expected, ctx));

        // Temporal
        map.put(TemporalOperator.BEFORE, (actual, expected, ctx) -> TemporalOperators.isBefore(actual, expected));
        map.put(TemporalOperator.AFTER, (actual, expected, ctx) -> TemporalOperators.isAfter(actual, expected));
        map.put(TemporalOperator.BETWEEN_DATES, (actual, expected, ctx) -> TemporalOperators.isBetweenDates(actual, expected));
        map.put(TemporalOperator.WITHIN_LAST, TemporalOperators::withinLast);
        map.put(TemporalOperator.OLDER_THAN, TemporalOperators::olderThan);
        map.put(TemporalOperator.TIME_OF_DAY_BETWEEN, (actual, expected, ctx) -> TemporalOperators.timeOfDayBetween(actual, expected));
        map.put(TemporalOperator.DAY_OF_WEEK_IN, (actual, expected, ctx) -> TemporalOperators.dayOfWeekIn(actual, expected));

        // Network & geolocation
        map.put(NetworkGeolocationOperator.IP_IN_CIDR, (actual, expected, ctx) -> NetworkAndGeoOperators.ipInCidr(actual, expected));
        map.put(NetworkGeolocationOperator.IP_NOT_IN_CIDR, (actual, expected, ctx) -> actual != null && !NetworkAndGeoOperators.ipInCidr(actual, expected));
        map.put(NetworkGeolocationOperator.GEO_DISTANCE_GREATER_THAN, (actual, expected, ctx) -> NetworkAndGeoOperators.geoDistanceGreaterThan(actual, expected));
        map.put(NetworkGeolocationOperator.GEO_WITHIN_RADIUS, (actual, expected, ctx) -> NetworkAndGeoOperators.geoWithinRadius(actual, expected));

        // Nullability & emptiness
        map.put(NullabilityOperator.IS_NULL, (actual, expected, ctx) -> actual == null);
        map.put(NullabilityOperator.IS_NOT_NULL, (actual, expected, ctx) -> actual != null);
        map.put(NullabilityOperator.IS_BLANK, (actual, expected, ctx) -> TextOperators.isBlank(actual));
        map.put(NullabilityOperator.IS_NOT_BLANK, (actual, expected, ctx) -> !TextOperators.isBlank(actual));
        map.put(NullabilityOperator.IS_EMPTY, (actual, expected, ctx) -> TextOperators.isEmpty(actual));
        map.put(NullabilityOperator.IS_NOT_EMPTY, (actual, expected, ctx) -> !TextOperators.isEmpty(actual));

        return map;
    }

    /**
     * Converts any value into a canonical hash/equality key so numerically equivalent values
     * ({@code 10}, {@code 10L}, {@code 10.0}, {@code new BigDecimal("10.00")}) map to the same key.
     */
    public static Object canonicalKey(Object value) {
        if (value instanceof Number number) {
            BigDecimal bd = toBigDecimal(number);
            if (bd != null) {
                BigDecimal stripped = bd.stripTrailingZeros();
                return stripped.compareTo(BigDecimal.ZERO) == 0 ? BigDecimal.ZERO : stripped;
            }
        }
        return value;
    }

    public static boolean valuesEqual(Object actual, Object expected) {
        if (actual == expected) {
            return true;
        }
        if (actual == null || expected == null) {
            return false;
        }
        if (actual instanceof Number a && expected instanceof Number e) {
            BigDecimal bdA = toBigDecimal(a);
            BigDecimal bdE = toBigDecimal(e);
            if (bdA != null && bdE != null) {
                return bdA.compareTo(bdE) == 0;
            }
            return Objects.equals(actual, expected);
        }
        return Objects.equals(actual, expected);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static OptionalInt compare(Object actual, Object expected) {
        if (actual == null || expected == null) {
            return OptionalInt.empty();
        }
        if (actual instanceof Number a && expected instanceof Number e) {
            BigDecimal bdA = toBigDecimal(a);
            BigDecimal bdE = toBigDecimal(e);
            if (bdA == null || bdE == null) {
                return OptionalInt.empty();
            }
            return OptionalInt.of(bdA.compareTo(bdE));
        }
        if (actual.getClass().equals(expected.getClass()) && actual instanceof Comparable comparable) {
            return OptionalInt.of(comparable.compareTo(expected));
        }
        return OptionalInt.empty();
    }

    private static boolean evaluateBetween(Object actual, Object expected) {
        if (actual == null || expected == null) {
            return false;
        }
        List<Object> bounds = toList(expected);
        if (bounds.size() != 2) {
            return false;
        }
        OptionalInt lower = compare(actual, bounds.get(0));
        OptionalInt upper = compare(actual, bounds.get(1));
        return lower.isPresent() && upper.isPresent()
            && lower.getAsInt() >= 0 && upper.getAsInt() <= 0;
    }

    private static boolean evaluateNotBetween(Object actual, Object expected) {
        if (actual == null || expected == null) {
            return false;
        }
        List<Object> bounds = toList(expected);
        if (bounds.size() != 2) {
            return false;
        }
        OptionalInt lower = compare(actual, bounds.get(0));
        OptionalInt upper = compare(actual, bounds.get(1));
        return lower.isPresent() && upper.isPresent()
            && (lower.getAsInt() < 0 || upper.getAsInt() > 0);
    }

    private static boolean evaluateMultipleOf(Object actual, Object expected) {
        if (!(actual instanceof Number a) || !(expected instanceof Number e)) {
            return false;
        }
        BigDecimal bdA = toBigDecimal(a);
        BigDecimal bdE = toBigDecimal(e);
        if (bdA == null || bdE == null || bdE.compareTo(BigDecimal.ZERO) == 0) {
            return false;
        }
        return bdA.remainder(bdE).compareTo(BigDecimal.ZERO) == 0;
    }

    private static boolean evaluateContains(Object actual, Object expected) {
        if (actual == null) {
            return false;
        }
        if (actual instanceof CharSequence a && expected instanceof CharSequence e) {
            return a.toString().contains(e.toString());
        }
        if (actual instanceof Collection<?> || actual.getClass().isArray()) {
            for (Object item : toList(actual)) {
                if (valuesEqual(item, expected)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean evaluateIn(Object actual, Object expected) {
        if (expected == null || !isCollectionOrArray(expected)) {
            return false;
        }
        for (Object item : toList(expected)) {
            if (valuesEqual(actual, item)) {
                return true;
            }
        }
        return false;
    }

    private static boolean evaluateContainsAny(Object actual, Object expected) {
        if (!isCollectionOrArray(actual) || !isCollectionOrArray(expected)) {
            return false;
        }
        Set<Object> actualSet = canonicalSet(actual);
        for (Object item : toList(expected)) {
            if (actualSet.contains(canonicalKey(item))) {
                return true;
            }
        }
        return false;
    }

    private static boolean evaluateContainsAll(Object actual, Object expected) {
        if (!isCollectionOrArray(actual) || !isCollectionOrArray(expected)) {
            return false;
        }
        List<Object> expectedList = toList(expected);
        if (expectedList.isEmpty()) {
            return true;
        }
        Set<Object> actualSet = canonicalSet(actual);
        for (Object item : expectedList) {
            if (!actualSet.contains(canonicalKey(item))) {
                return false;
            }
        }
        return true;
    }

    private static boolean evaluateDisjoint(Object actual, Object expected) {
        if (!isCollectionOrArray(actual) || !isCollectionOrArray(expected)) {
            return false;
        }
        return !evaluateContainsAny(actual, expected);
    }

    private static boolean evaluateInList(Object actual, Object expected, EvaluationContext ctx) {
        if (actual == null || expected == null || ctx == null || ctx.listProvider() == null) {
            return false;
        }
        return ctx.listProvider().contains(ctx.mandatorId(), expected.toString(), actual);
    }

    private static boolean evaluatePrefixInList(Object actual, Object expected, EvaluationContext ctx) {
        if (actual == null || expected == null || ctx == null || ctx.listProvider() == null) {
            return false;
        }
        return ctx.listProvider().matchesAnyPrefix(ctx.mandatorId(), expected.toString(), actual);
    }

    private static boolean evaluateRegex(Object actual, Object expected) {
        if (actual == null || expected == null) {
            return false;
        }
        String regex = expected.toString();
        Pattern compiled = REGEX_CACHE.getOrCompute(regex, key -> {
            try {
                return Pattern.compile(key);
            } catch (PatternSyntaxException e) {
                return null;
            }
        });
        return compiled != null && compiled.matcher(actual.toString()).matches();
    }

    public static BigDecimal toBigDecimal(Number number) {
        if (number == null) {
            return null;
        }
        if (number instanceof BigDecimal bd) {
            return bd;
        }
        if (number instanceof Byte || number instanceof Short || number instanceof Integer || number instanceof Long) {
            return BigDecimal.valueOf(number.longValue());
        }
        if (number instanceof Double d && !Double.isFinite(d)) {
            return null;
        }
        if (number instanceof Float f && !Float.isFinite(f)) {
            return null;
        }
        try {
            return new BigDecimal(number.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static boolean isCollectionOrArray(Object value) {
        return value != null && (value instanceof Collection<?> || value.getClass().isArray());
    }

    static List<Object> toList(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof Collection<?> col) {
            return new ArrayList<>(col);
        }
        if (value.getClass().isArray()) {
            int length = Array.getLength(value);
            List<Object> result = new ArrayList<>(length);
            for (int i = 0; i < length; i++) {
                result.add(Array.get(value, i));
            }
            return result;
        }
        return List.of();
    }

    private static Set<Object> canonicalSet(Object collectionOrArray) {
        List<Object> items = toList(collectionOrArray);
        Set<Object> set = new HashSet<>(items.size() * 2);
        for (Object item : items) {
            set.add(canonicalKey(item));
        }
        return set;
    }
}
