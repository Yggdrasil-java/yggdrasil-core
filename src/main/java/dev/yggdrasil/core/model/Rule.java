package dev.yggdrasil.core.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A single scoring/decision rule within a {@link ModelRevision}.
 * Higher {@code priority} values are evaluated first.
 * Supports {@link RuleMode#SHADOW} observation mode and optional {@code validFrom}/{@code validUntil}
 * effective time windows evaluated deterministically against the incoming event timestamp.
 */
public record Rule(
    String id,
    String name,
    String description,
    int priority,
    RuleMode mode,
    Instant validFrom,
    Instant validUntil,
    ConditionNode condition,
    Double score,
    ScoreMode scoreMode,
    String decision,
    List<String> reasonCodes,
    Map<String, Object> output
) {

    public Rule {
        mode = mode == null ? RuleMode.ACTIVE : mode;
        scoreMode = scoreMode == null ? ScoreMode.ADD : scoreMode;
        reasonCodes = reasonCodes == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(reasonCodes));
        output = output == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(output));
    }

    public boolean isEnabled() {
        return mode != RuleMode.DISABLED;
    }

    public boolean isShadow() {
        return mode == RuleMode.SHADOW;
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
        private RuleMode mode = RuleMode.ACTIVE;
        private Instant validFrom;
        private Instant validUntil;
        private ConditionNode condition;
        private Double score;
        private ScoreMode scoreMode = ScoreMode.ADD;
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

        public Builder mode(RuleMode mode) {
            this.mode = mode;
            return this;
        }

        public Builder shadow() {
            this.mode = RuleMode.SHADOW;
            return this;
        }

        public Builder enabled(boolean enabled) {
            this.mode = enabled ? RuleMode.ACTIVE : RuleMode.DISABLED;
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

        public Builder score(double score) {
            this.score = score;
            return this;
        }

        public Builder score(double score, ScoreMode scoreMode) {
            this.score = score;
            this.scoreMode = scoreMode;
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

        public Builder reasonCodes(List<String> reasonCodes) {
            this.reasonCodes = reasonCodes;
            return this;
        }

        public Builder output(Map<String, Object> output) {
            this.output = output;
            return this;
        }

        public Rule build() {
            return new Rule(
                id, name, description, priority, mode, validFrom, validUntil,
                condition, score, scoreMode, decision, reasonCodes, output
            );
        }
    }
}
