package dev.yggdrasil.core.resolver;

import dev.yggdrasil.core.concurrency.BoundedConcurrentCache;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Pre-parsed representation of a fact path (e.g. {@code "customer.address.country"},
 * {@code "items[0].sku"}, {@code "items.length"}) with a bounded LRU cache to avoid
 * repeated regex {@code split("\\.")} allocations on the hot evaluation path.
 */
public final class FieldPath {

    private static final int MAX_CACHE_SIZE = 4096;

    private static final BoundedConcurrentCache<String, FieldPath> CACHE =
        new BoundedConcurrentCache<>(MAX_CACHE_SIZE);

    private final String rawPath;
    private final FieldPathSegment[] segments;

    private FieldPath(String rawPath, FieldPathSegment[] segments) {
        this.rawPath = rawPath;
        this.segments = segments;
    }

    public static FieldPath parse(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        return CACHE.getOrCompute(path, FieldPath::compile);
    }

    public String rawPath() {
        return rawPath;
    }

    public Object resolve(Map<String, Object> root) {
        if (root == null || root.isEmpty()) {
            return null;
        }
        // Fast path: direct key match (handles literal keys containing dots like "counter.tx_10m")
        if (root.containsKey(rawPath)) {
            return root.get(rawPath);
        }

        Object current = root;
        for (FieldPathSegment segment : segments) {
            if (current == null) {
                return null;
            }
            current = segment.apply(current);
        }
        return current;
    }

    private static FieldPath compile(String path) {
        List<FieldPathSegment> parsed = new ArrayList<>();
        int start = 0;
        int len = path.length();
        for (int i = 0; i <= len; i++) {
            if (i == len || path.charAt(i) == '.') {
                String raw = path.substring(start, i);
                parsed.add(parseSegment(raw));
                start = i + 1;
            }
        }
        return new FieldPath(path, parsed.toArray(new FieldPathSegment[0]));
    }

    private static FieldPathSegment parseSegment(String raw) {
        int bracketStart = raw.indexOf('[');
        if (bracketStart >= 0 && raw.endsWith("]")) {
            String prop = raw.substring(0, bracketStart);
            String idxStr = raw.substring(bracketStart + 1, raw.length() - 1);
            int idx = parseNonNegativeInt(idxStr);
            return new FieldPathSegment(prop, true, idx, -1, isSizeOrLength(prop));
        }
        int plainIndex = parseNonNegativeInt(raw);
        return new FieldPathSegment(raw, false, -1, plainIndex, isSizeOrLength(raw));
    }

    private static boolean isSizeOrLength(String prop) {
        return "size".equals(prop) || "length".equals(prop);
    }

    /**
     * Safely parses a non-negative 32-bit integer, returning {@code -1} on non-digits
     * or integer overflow (avoiding {@link NumberFormatException}).
     */
    static int parseNonNegativeInt(String value) {
        if (value == null || value.isEmpty() || value.length() > 10) {
            return -1;
        }
        long acc = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            acc = acc * 10 + (c - '0');
            if (acc > Integer.MAX_VALUE) {
                return -1;
            }
        }
        return (int) acc;
    }
}
