package dev.yggdrasil.core.profiling;

import dev.yggdrasil.core.resolver.FieldPath;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Timestamped incoming or historical event evaluated by the engine.
 * {@code actualLabel} is optional and used during simulation/back-testing
 * (e.g. {@code "FRAUD"} or {@code "LEGIT"}) to compute catch rate and false positive rate.
 */
public record EventRecord(
    String eventId,
    String mandatorId,
    Instant timestamp,
    Map<String, Object> facts,
    String actualLabel
) {

    public EventRecord {
        eventId = (eventId == null || eventId.isBlank()) ? UUID.randomUUID().toString() : eventId;
        timestamp = timestamp == null ? Instant.now() : timestamp;
        facts = facts == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(facts));
    }

    /**
     * Zero-copy field resolution directly against this event's immutable facts map.
     */
    public Object resolve(String path) {
        if (path == null || path.isBlank() || facts.isEmpty()) {
            return null;
        }
        if (facts.containsKey(path)) {
            return facts.get(path);
        }
        FieldPath parsed = FieldPath.parse(path);
        return parsed == null ? null : parsed.resolve(facts);
    }

    /**
     * Zero-copy field resolution using a pre-parsed {@link FieldPath}.
     */
    public Object resolve(FieldPath path) {
        return (path == null || facts.isEmpty()) ? null : path.resolve(facts);
    }

    public static EventRecord of(String mandatorId, Map<String, Object> facts) {
        return new EventRecord(null, mandatorId, Instant.now(), facts, null);
    }

    public static EventRecord of(String eventId, String mandatorId, Instant timestamp, Map<String, Object> facts) {
        return new EventRecord(eventId, mandatorId, timestamp, facts, null);
    }

    public static EventRecord labeled(
        String eventId,
        String mandatorId,
        Instant timestamp,
        Map<String, Object> facts,
        String actualLabel
    ) {
        return new EventRecord(eventId, mandatorId, timestamp, facts, actualLabel);
    }
}
