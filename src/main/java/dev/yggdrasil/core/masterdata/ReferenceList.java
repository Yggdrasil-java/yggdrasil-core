package dev.yggdrasil.core.masterdata;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable named reference list (watchlist, allowlist, denylist, risk-country table, etc.)
 * consulted by rules via {@code IN_LIST} / {@code NOT_IN_LIST} without modifying rule logic.
 * <p>
 * Maintains an internal normalized {@link Set} when {@code caseInsensitive} is enabled so
 * membership checks run in O(1) time regardless of list size.
 */
public final class ReferenceList {

    private final String name;
    private final String description;
    private final String mandatorId;
    private final boolean caseInsensitive;
    private final Set<String> entries;
    private final Set<String> normalizedEntries;

    @JsonCreator
    public ReferenceList(
        @JsonProperty("name") String name,
        @JsonProperty("description") String description,
        @JsonProperty("mandatorId") String mandatorId,
        @JsonProperty("caseInsensitive") boolean caseInsensitive,
        @JsonProperty("entries") Set<String> entries
    ) {
        this.name = name;
        this.description = description;
        this.mandatorId = mandatorId;
        this.caseInsensitive = caseInsensitive;
        this.entries = entries == null
            ? Set.of()
            : Collections.unmodifiableSet(new LinkedHashSet<>(entries));

        if (caseInsensitive && !this.entries.isEmpty()) {
            Set<String> lower = new HashSet<>(this.entries.size() * 2);
            for (String entry : this.entries) {
                if (entry != null) {
                    lower.add(entry.toLowerCase(Locale.ROOT));
                }
            }
            this.normalizedEntries = Set.copyOf(lower);
        } else {
            this.normalizedEntries = Set.of();
        }
    }

    public static ReferenceList of(String mandatorId, String name, String... entries) {
        return new ReferenceList(name, null, mandatorId, false, new LinkedHashSet<>(List.of(entries)));
    }

    public static ReferenceList caseInsensitive(String mandatorId, String name, String... entries) {
        return new ReferenceList(name, null, mandatorId, true, new LinkedHashSet<>(List.of(entries)));
    }

    @JsonProperty("name")
    public String name() {
        return name;
    }

    @JsonProperty("description")
    public String description() {
        return description;
    }

    @JsonProperty("mandatorId")
    public String mandatorId() {
        return mandatorId;
    }

    @JsonProperty("caseInsensitive")
    public boolean caseInsensitive() {
        return caseInsensitive;
    }

    @JsonProperty("entries")
    public Set<String> entries() {
        return entries;
    }

    public boolean containsValue(Object value) {
        if (value == null) {
            return false;
        }
        String candidate = value.toString();
        if (!caseInsensitive) {
            return entries.contains(candidate);
        }
        return normalizedEntries.contains(candidate.toLowerCase(Locale.ROOT));
    }

    /**
     * Checks whether any entry in this list is a prefix of {@code value}
     * (useful for card BIN lists, phone country codes, or URL prefixes).
     */
    public boolean matchesAnyPrefix(Object value) {
        if (value == null) {
            return false;
        }
        String candidate = caseInsensitive
            ? value.toString().toLowerCase(Locale.ROOT)
            : value.toString();
        Set<String> source = caseInsensitive ? normalizedEntries : entries;
        for (String prefix : source) {
            if (prefix != null && !prefix.isEmpty() && candidate.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ReferenceList that)) {
            return false;
        }
        return caseInsensitive == that.caseInsensitive
            && Objects.equals(name, that.name)
            && Objects.equals(description, that.description)
            && Objects.equals(mandatorId, that.mandatorId)
            && Objects.equals(entries, that.entries);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, description, mandatorId, caseInsensitive, entries);
    }

    @Override
    public String toString() {
        return "ReferenceList[name=" + name
            + ", mandatorId=" + mandatorId
            + ", caseInsensitive=" + caseInsensitive
            + ", entriesCount=" + entries.size() + "]";
    }
}
