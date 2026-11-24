package dev.yggdrasil.core;

import dev.yggdrasil.core.evaluator.EvaluationContext;
import dev.yggdrasil.core.evaluator.OperatorRegistry;
import dev.yggdrasil.core.masterdata.InMemoryListProvider;
import dev.yggdrasil.core.masterdata.ReferenceList;
import dev.yggdrasil.core.model.operator.CollectionOperator;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.operator.NetworkGeolocationOperator;
import dev.yggdrasil.core.model.operator.NullabilityOperator;
import dev.yggdrasil.core.model.operator.ReferenceListOperator;
import dev.yggdrasil.core.model.operator.TemporalOperator;
import dev.yggdrasil.core.model.operator.TextOperator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OperatorEvaluatorTest {

    private final OperatorRegistry registry = OperatorRegistry.withDefaults();

    @Test
    void comparesNumbersRangesAndMultiples() {
        assertTrue(registry.get(ComparisonOperator.EQUALS).evaluate(18, 18.0));
        assertTrue(registry.get(ComparisonOperator.EQUALS).evaluate(18L, new BigDecimal("18.00")));
        assertFalse(registry.get(ComparisonOperator.NOT_EQUALS).evaluate(10, 10.0));
        assertTrue(registry.get(ComparisonOperator.GREATER_THAN).evaluate(25.5, 25));
        assertTrue(registry.get(ComparisonOperator.LESS_THAN_OR_EQUALS).evaluate(10, 10.0));
        assertFalse(registry.get(ComparisonOperator.GREATER_THAN).evaluate(Double.NaN, 1));

        assertTrue(registry.get(ComparisonOperator.BETWEEN).evaluate(15, List.of(10, 20)));
        assertFalse(registry.get(ComparisonOperator.BETWEEN).evaluate(21, List.of(10, 20)));
        assertTrue(registry.get(ComparisonOperator.NOT_BETWEEN).evaluate(21, List.of(10, 20)));
        assertFalse(registry.get(ComparisonOperator.NOT_BETWEEN).evaluate(15, List.of(10, 20)));
        assertFalse(registry.get(ComparisonOperator.NOT_BETWEEN).evaluate(null, List.of(10, 20)));

        assertTrue(registry.get(ComparisonOperator.IS_MULTIPLE_OF).evaluate(500, 100));
        assertTrue(registry.get(ComparisonOperator.IS_MULTIPLE_OF).evaluate(new BigDecimal("250.00"), 50));
        assertFalse(registry.get(ComparisonOperator.IS_MULTIPLE_OF).evaluate(505, 100));
        assertFalse(registry.get(ComparisonOperator.IS_MULTIPLE_OF).evaluate(500, 0));
    }

    @Test
    void evaluatesTextIgnoreCaseFuzzyRegexBlankAndEmptyOperators() {
        assertTrue(registry.get(TextOperator.EQUALS_IGNORE_CASE).evaluate("Brasil", "BRASIL"));
        assertFalse(registry.get(TextOperator.NOT_EQUALS_IGNORE_CASE).evaluate("Brasil", "BRASIL"));
        assertTrue(registry.get(TextOperator.CONTAINS).evaluate("yggdrasil-engine", "engine"));
        assertTrue(registry.get(TextOperator.CONTAINS_IGNORE_CASE).evaluate("Yggdrasil-Engine", "engine"));
        assertTrue(registry.get(TextOperator.STARTS_WITH).evaluate("BR-001", "BR-"));
        assertTrue(registry.get(TextOperator.STARTS_WITH_IGNORE_CASE).evaluate("br-001", "BR-"));
        assertTrue(registry.get(TextOperator.ENDS_WITH).evaluate("report.pdf", ".pdf"));
        assertTrue(registry.get(TextOperator.ENDS_WITH_IGNORE_CASE).evaluate("REPORT.PDF", ".pdf"));
        assertTrue(registry.get(TextOperator.MATCHES_REGEX).evaluate("ABC-1234", "^[A-Z]{3}-\\d{4}$"));
        assertTrue(registry.get(TextOperator.NOT_MATCHES_REGEX).evaluate("1234", "^[A-Z]{3}-\\d{4}$"));

        // Fuzzy match (Levenshtein)
        assertTrue(registry.get(TextOperator.FUZZY_MATCH).evaluate("Jonh Doe", "John Doe"));
        assertTrue(registry.get(TextOperator.FUZZY_MATCH).evaluate("Matheus Silva", Map.of("target", "Mateus Silva", "minSimilarity", 0.90)));
        assertFalse(registry.get(TextOperator.FUZZY_MATCH).evaluate("Alice", List.of("Roberto", 0.70)));

        // Null / blank / empty
        assertTrue(registry.get(NullabilityOperator.IS_NULL).evaluate(null, null));
        assertTrue(registry.get(NullabilityOperator.IS_NOT_NULL).evaluate("value", null));
        assertTrue(registry.get(NullabilityOperator.IS_BLANK).evaluate("   ", null));
        assertTrue(registry.get(NullabilityOperator.IS_BLANK).evaluate(List.of(), null));
        assertTrue(registry.get(NullabilityOperator.IS_NOT_BLANK).evaluate("ok", null));
        assertTrue(registry.get(NullabilityOperator.IS_EMPTY).evaluate("", null));
        assertFalse(registry.get(NullabilityOperator.IS_EMPTY).evaluate(" ", null));
        assertTrue(registry.get(NullabilityOperator.IS_NOT_EMPTY).evaluate(List.of("x"), null));
    }

    @Test
    void evaluatesCollectionAndSetOperators() {
        assertTrue(registry.get(TextOperator.CONTAINS).evaluate(List.of("A", "B", "C"), "B"));
        assertTrue(registry.get(TextOperator.NOT_CONTAINS).evaluate(List.of("A", "B"), "Z"));
        assertTrue(registry.get(CollectionOperator.IN).evaluate(2, List.of(1.0, 2.0, 3.0)));
        assertTrue(registry.get(CollectionOperator.NOT_IN).evaluate("US", List.of("BR", "AR")));

        assertTrue(registry.get(CollectionOperator.CONTAINS_ANY).evaluate(List.of("VIP", "CRYPTO"), List.of("CRYPTO", "GAMBLING")));
        assertFalse(registry.get(CollectionOperator.CONTAINS_ANY).evaluate(List.of("VIP"), List.of("CRYPTO", "GAMBLING")));
        assertTrue(registry.get(CollectionOperator.CONTAINS_ALL).evaluate(List.of(1, 2.0, 3), List.of(1.0, 2)));
        assertFalse(registry.get(CollectionOperator.CONTAINS_ALL).evaluate(List.of("A"), List.of("A", "B")));
        assertTrue(registry.get(CollectionOperator.DISJOINT).evaluate(List.of("A", "B"), List.of("C", "D")));
        assertFalse(registry.get(CollectionOperator.DISJOINT).evaluate(List.of("A", "B"), List.of("B", "C")));
    }

    @Test
    void evaluatesMasterdataListAndPrefixOperatorsWithMandatorIsolation() {
        InMemoryListProvider lists = new InMemoryListProvider()
            .register(ReferenceList.of("mandator-a", "blocked_cards", "CARD-999"))
            .register(ReferenceList.of("mandator-a", "high_risk_bins", "411111", "550000"))
            .register(ReferenceList.caseInsensitive(null, "high_risk_countries", "KP", "IR"));

        EvaluationContext ctxA = new EvaluationContext("mandator-a", lists);
        EvaluationContext ctxB = new EvaluationContext("mandator-b", lists);

        assertTrue(registry.get(ReferenceListOperator.IN_LIST).evaluate("CARD-999", "blocked_cards", ctxA));
        assertFalse(registry.get(ReferenceListOperator.IN_LIST).evaluate("CARD-999", "blocked_cards", ctxB));
        assertTrue(registry.get(ReferenceListOperator.NOT_IN_LIST).evaluate("CARD-999", "blocked_cards", ctxB));
        assertTrue(registry.get(ReferenceListOperator.IN_LIST).evaluate("kp", "high_risk_countries", ctxB));

        assertTrue(registry.get(ReferenceListOperator.PREFIX_IN_LIST).evaluate("4111110000123456", "high_risk_bins", ctxA));
        assertFalse(registry.get(ReferenceListOperator.PREFIX_IN_LIST).evaluate("4222220000123456", "high_risk_bins", ctxA));
        assertTrue(registry.get(ReferenceListOperator.PREFIX_NOT_IN_LIST).evaluate("4222220000123456", "high_risk_bins", ctxA));
    }

    @Test
    void evaluatesTemporalOperatorsDeterministically() {
        Instant evalTime = Instant.parse("2026-12-13T03:30:00Z"); // Sunday 03:30 UTC
        EvaluationContext ctx = EvaluationContext.at(evalTime);

        assertTrue(registry.get(TemporalOperator.BEFORE).evaluate("2026-12-10T00:00:00Z", "2026-12-13T00:00:00Z", ctx));
        assertTrue(registry.get(TemporalOperator.AFTER).evaluate("2026-12-14", "2026-12-13", ctx));
        assertTrue(registry.get(TemporalOperator.BETWEEN_DATES).evaluate(
            "2026-12-13T03:30:00Z",
            List.of("2026-12-01", "2026-12-31"),
            ctx
        ));

        // Account created 2 days ago -> within last 7d, not older than 7d
        assertTrue(registry.get(TemporalOperator.WITHIN_LAST).evaluate("2026-12-11T03:30:00Z", "7d", ctx));
        assertTrue(registry.get(TemporalOperator.WITHIN_LAST).evaluate("2026-12-13T03:10:00Z", "PT30M", ctx));
        assertFalse(registry.get(TemporalOperator.WITHIN_LAST).evaluate("2026-12-01T00:00:00Z", "P7D", ctx));
        assertTrue(registry.get(TemporalOperator.OLDER_THAN).evaluate("2026-12-01T00:00:00Z", "7d", ctx));

        // Overnight time window (22:00 -> 05:00) matches 03:30
        assertTrue(registry.get(TemporalOperator.TIME_OF_DAY_BETWEEN).evaluate(evalTime, List.of("22:00", "05:00"), ctx));
        assertFalse(registry.get(TemporalOperator.TIME_OF_DAY_BETWEEN).evaluate("14:00", List.of("22:00", "05:00"), ctx));

        // 2026-12-13 is Sunday
        assertTrue(registry.get(TemporalOperator.DAY_OF_WEEK_IN).evaluate(evalTime, List.of("SATURDAY", "SUNDAY"), ctx));
        assertFalse(registry.get(TemporalOperator.DAY_OF_WEEK_IN).evaluate(evalTime, List.of("MONDAY", "FRIDAY"), ctx));
    }

    @Test
    void evaluatesNetworkCidrAndGeoHaversineOperators() {
        // IPv4 & IPv6 CIDR
        assertTrue(registry.get(NetworkGeolocationOperator.IP_IN_CIDR).evaluate("10.20.30.40", "10.0.0.0/8"));
        assertTrue(registry.get(NetworkGeolocationOperator.IP_IN_CIDR).evaluate("192.168.1.55", List.of("10.0.0.0/8", "192.168.1.0/24")));
        assertFalse(registry.get(NetworkGeolocationOperator.IP_IN_CIDR).evaluate("8.8.8.8", "10.0.0.0/8"));
        assertTrue(registry.get(NetworkGeolocationOperator.IP_NOT_IN_CIDR).evaluate("8.8.8.8", "10.0.0.0/8"));
        assertTrue(registry.get(NetworkGeolocationOperator.IP_IN_CIDR).evaluate("2001:db8:abcd::1", "2001:db8::/32"));
        assertFalse(registry.get(NetworkGeolocationOperator.IP_IN_CIDR).evaluate("not-an-ip.example", "10.0.0.0/8"));

        // Geolocation: Sao Paulo (-23.5505, -46.6333) to Rio de Janeiro (-22.9068, -43.1729) is ~357 km
        Map<String, Object> saoPaulo = Map.of("lat", -23.5505, "lon", -46.6333);
        Map<String, Object> rioTarget300 = Map.of("lat", -22.9068, "lon", -43.1729, "km", 300);
        Map<String, Object> rioTarget400 = Map.of("lat", -22.9068, "lon", -43.1729, "radiusKm", 400);

        assertTrue(registry.get(NetworkGeolocationOperator.GEO_DISTANCE_GREATER_THAN).evaluate(saoPaulo, rioTarget300));
        assertFalse(registry.get(NetworkGeolocationOperator.GEO_DISTANCE_GREATER_THAN).evaluate(saoPaulo, rioTarget400));
        assertTrue(registry.get(NetworkGeolocationOperator.GEO_WITHIN_RADIUS).evaluate(saoPaulo, rioTarget400));
        assertTrue(registry.get(NetworkGeolocationOperator.GEO_WITHIN_RADIUS).evaluate("-23.5505,-46.6333", List.of(-23.56, -46.64, 5)));
    }
}
