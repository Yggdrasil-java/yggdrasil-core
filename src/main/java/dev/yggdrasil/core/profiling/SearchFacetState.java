package dev.yggdrasil.core.profiling;

import dev.yggdrasil.core.resolver.FieldPath;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-query facet frequency counter for a single event field or built-in metadata field.
 */
final class SearchFacetState {

    private final String fieldName;
    private final FieldPath fieldPath;
    private final Map<String, Long> counts = new LinkedHashMap<>();

    SearchFacetState(String fieldName) {
        this.fieldName = fieldName;
        this.fieldPath = FieldPath.parse(fieldName);
    }

    String fieldName() {
        return fieldName;
    }

    Map<String, Long> counts() {
        return counts;
    }

    void accept(EventRecord event) {
        Object value = resolveField(event, fieldName, fieldPath);
        String bucket = value == null ? "<NULL>" : value.toString();
        counts.merge(bucket, 1L, Long::sum);
    }

    private static Object resolveField(EventRecord event, String rawField, FieldPath parsedPath) {
        if ("_actualLabel".equals(rawField)) {
            return event.actualLabel();
        }
        if ("_mandatorId".equals(rawField)) {
            return event.mandatorId();
        }
        if ("_eventId".equals(rawField)) {
            return event.eventId();
        }
        return event.resolve(parsedPath);
    }
}
