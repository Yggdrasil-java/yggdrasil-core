package dev.yggdrasil.core.profiling;

import dev.yggdrasil.core.model.ConditionNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Behavioral precedent attribute (equivalent to Precedents in IBM Safer Payments).
 * Inspects the immediately preceding event matching the same single or composite {@code indexFields}
 * (for example, previous country, time elapsed, or GPS travel distance/speed).
 */
public record PrecedentDefinition(
    String name,
    String description,
    List<String> indexFields,
    String targetField,
    PrecedentOperation operation,
    Long maxLookbackSeconds,
    ConditionNode filter
) {

    public PrecedentDefinition {
        indexFields = indexFields == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(indexFields));
    }

    public static PrecedentDefinition previousValue(String name, String indexField, String targetField) {
        return previousValue(name, List.of(indexField), targetField);
    }

    public static PrecedentDefinition previousValue(String name, List<String> indexFields, String targetField) {
        return new PrecedentDefinition(name, null, indexFields, targetField, PrecedentOperation.PREVIOUS_VALUE, null, null);
    }

    public static PrecedentDefinition secondsSincePrevious(String name, String indexField) {
        return secondsSincePrevious(name, List.of(indexField));
    }

    public static PrecedentDefinition secondsSincePrevious(String name, List<String> indexFields) {
        return new PrecedentDefinition(name, null, indexFields, null, PrecedentOperation.SECONDS_SINCE_PREVIOUS, null, null);
    }

    public static PrecedentDefinition changedFromPrevious(String name, String indexField, String targetField) {
        return changedFromPrevious(name, List.of(indexField), targetField);
    }

    public static PrecedentDefinition changedFromPrevious(String name, List<String> indexFields, String targetField) {
        return new PrecedentDefinition(name, null, indexFields, targetField, PrecedentOperation.CHANGED_FROM_PREVIOUS, null, null);
    }

    public static PrecedentDefinition geoDistanceKilometers(String name, String indexField, String locationField) {
        return geoDistanceKilometers(name, List.of(indexField), locationField);
    }

    public static PrecedentDefinition geoDistanceKilometers(String name, List<String> indexFields, String locationField) {
        return new PrecedentDefinition(name, null, indexFields, locationField, PrecedentOperation.GEO_DISTANCE_KILOMETERS, null, null);
    }

    public static PrecedentDefinition geoSpeedKilometersPerHour(String name, String indexField, String locationField) {
        return geoSpeedKilometersPerHour(name, List.of(indexField), locationField);
    }

    public static PrecedentDefinition geoSpeedKilometersPerHour(String name, List<String> indexFields, String locationField) {
        return new PrecedentDefinition(name, null, indexFields, locationField, PrecedentOperation.GEO_SPEED_KILOMETERS_PER_HOUR, null, null);
    }
}
