package dev.yggdrasil.core.model.operator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lazy initialization catalog avoiding circular class initialization between
 * the sealed {@link Operator} interface and its implementing category enums.
 */
final class OperatorCatalog {

    static final List<Operator> ALL;
    static final Map<String, Operator> BY_CODE;

    static {
        List<Operator> list = new ArrayList<>();
        Collections.addAll(list, ComparisonOperator.values());
        Collections.addAll(list, TextOperator.values());
        Collections.addAll(list, CollectionOperator.values());
        Collections.addAll(list, ReferenceListOperator.values());
        Collections.addAll(list, TemporalOperator.values());
        Collections.addAll(list, NetworkGeolocationOperator.values());
        Collections.addAll(list, NullabilityOperator.values());

        Map<String, Operator> map = new LinkedHashMap<>(list.size() * 2);
        for (Operator op : list) {
            if (map.put(op.code(), op) != null) {
                throw new IllegalStateException("Duplicate operator code registered: " + op.code());
            }
        }
        ALL = List.copyOf(list);
        BY_CODE = Collections.unmodifiableMap(map);
    }

    private OperatorCatalog() {
    }
}
