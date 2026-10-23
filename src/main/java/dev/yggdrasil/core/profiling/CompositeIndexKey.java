package dev.yggdrasil.core.profiling;

import dev.yggdrasil.core.evaluator.DefaultOperators;
import dev.yggdrasil.core.resolver.FieldPath;

import java.util.ArrayList;
import java.util.List;

/**
 * Canonicalized composite entity key used by {@link EntityEventIndex} so numerically equivalent
 * values (e.g. {@code 10} and {@code 10.0}) map to the same index bucket.
 */
record CompositeIndexKey(List<Object> values) {

    static CompositeIndexKey fromValues(List<Object> values) {
        List<Object> normalized = new ArrayList<>(values.size());
        for (Object value : values) {
            if (value == null) {
                return null;
            }
            normalized.add(DefaultOperators.canonicalKey(value));
        }
        return new CompositeIndexKey(normalized);
    }

    static CompositeIndexKey extractFrom(EventRecord event, List<FieldPath> parsedPaths) {
        List<Object> normalized = new ArrayList<>(parsedPaths.size());
        for (FieldPath path : parsedPaths) {
            Object value = event.resolve(path);
            if (value == null) {
                return null;
            }
            normalized.add(DefaultOperators.canonicalKey(value));
        }
        return new CompositeIndexKey(normalized);
    }
}
