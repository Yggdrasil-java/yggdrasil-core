package dev.yggdrasil.core.resolver;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable container of input and derived facts evaluated against a {@link dev.yggdrasil.core.model.ModelRevision}.
 * Supports nested map traversal via dot-notation (e.g. {@code "customer.address.country"}),
 * list/array indexing (e.g. {@code "items[0].price"} or {@code "items.0.price"}),
 * and collection/string {@code size} or {@code length} virtual properties via pre-parsed {@link FieldPath}s.
 */
public final class FactContext {

    private final Map<String, Object> facts;

    private FactContext(Map<String, Object> facts) {
        this.facts = facts == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(facts));
    }

    public static FactContext of(Map<String, Object> facts) {
        return new FactContext(facts);
    }

    public static FactContext empty() {
        return new FactContext(Map.of());
    }

    public Map<String, Object> asMap() {
        return facts;
    }

    /**
     * Returns a new {@link FactContext} containing all existing facts plus {@code overlay} entries
     * (overlay keys take precedence on conflict).
     */
    public FactContext withOverlay(Map<String, Object> overlay) {
        if (overlay == null || overlay.isEmpty()) {
            return this;
        }
        Map<String, Object> combined = new LinkedHashMap<>(facts);
        combined.putAll(overlay);
        return new FactContext(combined);
    }

    /**
     * Resolves a string field path using the cached {@link FieldPath} parser.
     */
    public Object resolve(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        if (facts.containsKey(path)) {
            return facts.get(path);
        }
        FieldPath parsed = FieldPath.parse(path);
        return parsed == null ? null : parsed.resolve(facts);
    }

    /**
     * Resolves a pre-parsed {@link FieldPath} without any path parsing overhead.
     */
    public Object resolve(FieldPath path) {
        return path == null ? null : path.resolve(facts);
    }
}
