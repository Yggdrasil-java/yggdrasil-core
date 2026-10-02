package dev.yggdrasil.core.resolver;

import java.lang.reflect.Array;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Single pre-parsed segment of a {@link FieldPath}, resolving map keys,
 * list/array indices, and {@code size}/{@code length} virtual properties.
 */
record FieldPathSegment(
    String property,
    boolean hasBracket,
    int bracketIndex,
    int plainIndex,
    boolean sizeOrLength
) {

    Object apply(Object current) {
        if (hasBracket) {
            if (bracketIndex < 0) {
                return null;
            }
            Object target = property.isEmpty() ? current : resolveProperty(current, property, sizeOrLength);
            return target == null ? null : resolveIndex(target, bracketIndex);
        }

        if (plainIndex >= 0 && (current instanceof List<?> || current.getClass().isArray())) {
            return resolveIndex(current, plainIndex);
        }

        return resolveProperty(current, property, sizeOrLength);
    }

    private static Object resolveProperty(Object current, String property, boolean sizeOrLength) {
        if (current instanceof Map<?, ?> map) {
            return map.get(property);
        }
        if (sizeOrLength) {
            if (current instanceof Collection<?> col) {
                return col.size();
            }
            if (current instanceof CharSequence seq) {
                return seq.length();
            }
            if (current.getClass().isArray()) {
                return Array.getLength(current);
            }
        }
        return null;
    }

    private static Object resolveIndex(Object target, int index) {
        if (index < 0) {
            return null;
        }
        if (target instanceof List<?> list) {
            return index < list.size() ? list.get(index) : null;
        }
        if (target.getClass().isArray()) {
            return index < Array.getLength(target) ? Array.get(target, index) : null;
        }
        return null;
    }
}
