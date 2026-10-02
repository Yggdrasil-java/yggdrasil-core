package dev.yggdrasil.core.masterdata;

import java.util.Optional;

/**
 * Pluggable masterdata lookup provider for {@code IN_LIST} and {@code NOT_IN_LIST} operators.
 * Implementations may back lists in memory, SQLite, or a distributed cache.
 */
public interface ListProvider {

    boolean contains(String mandatorId, String listName, Object value);

    default boolean matchesAnyPrefix(String mandatorId, String listName, Object value) {
        return findList(mandatorId, listName)
            .map(list -> list.matchesAnyPrefix(value))
            .orElse(false);
    }

    Optional<ReferenceList> findList(String mandatorId, String listName);

    static ListProvider empty() {
        return new InMemoryListProvider();
    }
}
