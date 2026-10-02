package dev.yggdrasil.core.masterdata;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe in-memory {@link ListProvider} supporting both mandator-scoped and global lists.
 * Mandator-specific lists take precedence over global lists ({@code mandatorId == null}).
 */
public final class InMemoryListProvider implements ListProvider {

    private static final String GLOBAL_SCOPE = "__GLOBAL__";

    private final ConcurrentHashMap<String, ReferenceList> lists = new ConcurrentHashMap<>();

    public InMemoryListProvider register(ReferenceList list) {
        Objects.requireNonNull(list, "list must not be null");
        Objects.requireNonNull(list.name(), "list name must not be null");
        lists.put(storageKey(list.mandatorId(), list.name()), list);
        return this;
    }

    public InMemoryListProvider remove(String mandatorId, String listName) {
        lists.remove(storageKey(mandatorId, listName));
        return this;
    }

    @Override
    public boolean contains(String mandatorId, String listName, Object value) {
        return findList(mandatorId, listName)
            .map(list -> list.containsValue(value))
            .orElse(false);
    }

    @Override
    public Optional<ReferenceList> findList(String mandatorId, String listName) {
        if (listName == null || listName.isBlank()) {
            return Optional.empty();
        }
        if (mandatorId != null && !mandatorId.isBlank()) {
            ReferenceList scoped = lists.get(storageKey(mandatorId, listName));
            if (scoped != null) {
                return Optional.of(scoped);
            }
        }
        return Optional.ofNullable(lists.get(storageKey(null, listName)));
    }

    private String storageKey(String mandatorId, String listName) {
        String scope = (mandatorId == null || mandatorId.isBlank()) ? GLOBAL_SCOPE : mandatorId;
        return scope + "::" + listName;
    }
}
