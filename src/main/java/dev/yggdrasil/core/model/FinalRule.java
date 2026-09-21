package dev.yggdrasil.core.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Post-scoring decision rule evaluated after all standard {@link Rule}s finish
 * (equivalent to Final Rules in IBM Safer Payments).
 * <p>
 * Final rules have access to all input & derived facts plus computed evaluation facts:
 * <ul>
 *   <li>{@code _score}: accumulated numeric score</li>
 *   <li>{@code _matchedRuleCount}: number of active standard rules that fired</li>
 *   <li>{@code _decision}: highest-severity decision proposed by standard rules (if any)</li>
 *   <li>{@code _reasonCodes}: list of reason codes collected from standard rules</li>
 * </ul>
 * Evaluated in descending {@code priority} order; the first matching final rule determines
 * the final decision.
 */
public record FinalRule(
    String id,
    String name,
    String description,
    int priority,
    boolean enabled,
    Instant validFrom,
    Instant validUntil,
    ConditionNode condition,
    String decision,
    List<String> reasonCodes,
    Map<String, Object> output
) {

    public FinalRule {
        reasonCodes = reasonCodes == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(reasonCodes));
        output = output == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(output));
    }

    public boolean isEffectiveAt(Instant timestamp) {
        if (timestamp == null) {
            return true;
        }
        if (validFrom != null && timestamp.isBefore(validFrom)) {
            return false;
        }
        if (validUntil != null && timestamp.isAfter(validUntil)) {
            return false;
        }
        return true;
    }

    public static Builder builder(String id, String name) {
        return new Builder(id, name);
    }

    public static final class Builder {
        private final String id;
        private final String name;
        private String description;
        private int priority = 0;
        private boolean enabled = true;
        private Instant validFrom;
        private Instant validUntil;
        private ConditionNode condition;
        private String decision;
        private List<String> reasonCodes = List.of();
        private Map<String, Object> output = Map.of();

        private Builder(String id, String name) {
            this.id = id;
            this.name = name;
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder priority(int priority) {
            this.priority = priority;
            return this;
        }

        public Builder enabled(boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        public Builder validFrom(Instant validFrom) {
            this.validFrom = validFrom;
            return this;
        }

        public Builder validUntil(Instant validUntil) {
            this.validUntil = validUntil;
            return this;
        }

        public Builder condition(ConditionNode condition) {
            this.condition = condition;
            return this;
        }

        public Builder decision(String decision) {
            this.decision = decision;
            return this;
        }

        public Builder reasonCodes(String... reasonCodes) {
            this.reasonCodes = List.of(reasonCodes);
            return this;
        }

        public Builder output(Map<String, Object> output) {
            this.output = output;
            return this;
        }

        public FinalRule build() {
            return new FinalRule(
                id, name, description, priority, enabled, validFrom, validUntil,
                condition, decision, reasonCodes, output
            );
        }
    }
}
