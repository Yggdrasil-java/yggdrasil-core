package dev.yggdrasil.core.model;

import dev.yggdrasil.core.profiling.CounterDefinition;
import dev.yggdrasil.core.profiling.PrecedentDefinition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Self-contained, versioned decision model revision belonging to a {@link Mandator}
 * (equivalent to a Champion/Challenger model revision in IBM Safer Payments).
 * <p>
 * Combines attribute schema metadata ({@code attributes}), behavioral profiling
 * ({@code counters} and {@code precedents}), scoring/decision {@code rules},
 * post-scoring {@code finalRules}, and configurable {@code decisions} into a single
 * JSON-serializable unit.
 */
public record ModelRevision(
    String id,
    String mandatorId,
    String key,
    String name,
    String description,
    int version,
    RevisionStatus status,
    ExecutionStrategy executionStrategy,
    List<AttributeDefinition> attributes,
    List<DecisionDefinition> decisions,
    String defaultDecision,
    List<CounterDefinition> counters,
    List<PrecedentDefinition> precedents,
    List<Rule> rules,
    List<FinalRule> finalRules,
    Map<String, Object> defaultOutput
) {

    public ModelRevision {
        status = status == null ? RevisionStatus.CHALLENGER : status;
        executionStrategy = executionStrategy == null ? ExecutionStrategy.ALL_MATCHES : executionStrategy;
        attributes = attributes == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(attributes));
        decisions = decisions == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(decisions));
        counters = counters == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(counters));
        precedents = precedents == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(precedents));
        rules = rules == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(rules));
        finalRules = finalRules == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(finalRules));
        defaultOutput = defaultOutput == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(defaultOutput));
    }

    public ModelRevision withStatus(RevisionStatus newStatus) {
        return new ModelRevision(
            id, mandatorId, key, name, description, version, newStatus, executionStrategy,
            attributes, decisions, defaultDecision, counters, precedents, rules, finalRules, defaultOutput
        );
    }

    public static Builder builder(String mandatorId, String key, String name) {
        return new Builder(mandatorId, key, name);
    }

    public static final class Builder {
        private String id;
        private final String mandatorId;
        private final String key;
        private final String name;
        private String description;
        private int version = 1;
        private RevisionStatus status = RevisionStatus.CHALLENGER;
        private ExecutionStrategy executionStrategy = ExecutionStrategy.ALL_MATCHES;
        private List<AttributeDefinition> attributes = List.of();
        private List<DecisionDefinition> decisions = List.of();
        private String defaultDecision;
        private List<CounterDefinition> counters = List.of();
        private List<PrecedentDefinition> precedents = List.of();
        private List<Rule> rules = List.of();
        private List<FinalRule> finalRules = List.of();
        private Map<String, Object> defaultOutput = Map.of();

        private Builder(String mandatorId, String key, String name) {
            this.mandatorId = mandatorId;
            this.key = key;
            this.name = name;
            this.id = key + "-v1";
        }

        public Builder id(String id) {
            this.id = id;
            return this;
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder version(int version) {
            this.version = version;
            return this;
        }

        public Builder status(RevisionStatus status) {
            this.status = status;
            return this;
        }

        public Builder executionStrategy(ExecutionStrategy executionStrategy) {
            this.executionStrategy = executionStrategy;
            return this;
        }

        public Builder attributes(List<AttributeDefinition> attributes) {
            this.attributes = attributes;
            return this;
        }

        public Builder decisions(List<DecisionDefinition> decisions) {
            this.decisions = decisions;
            return this;
        }

        public Builder defaultDecision(String defaultDecision) {
            this.defaultDecision = defaultDecision;
            return this;
        }

        public Builder counters(List<CounterDefinition> counters) {
            this.counters = counters;
            return this;
        }

        public Builder precedents(List<PrecedentDefinition> precedents) {
            this.precedents = precedents;
            return this;
        }

        public Builder rules(List<Rule> rules) {
            this.rules = rules;
            return this;
        }

        public Builder finalRules(List<FinalRule> finalRules) {
            this.finalRules = finalRules;
            return this;
        }

        public Builder defaultOutput(Map<String, Object> defaultOutput) {
            this.defaultOutput = defaultOutput;
            return this;
        }

        public ModelRevision build() {
            return new ModelRevision(
                id, mandatorId, key, name, description, version, status, executionStrategy,
                attributes, decisions, defaultDecision, counters, precedents, rules, finalRules, defaultOutput
            );
        }
    }
}
