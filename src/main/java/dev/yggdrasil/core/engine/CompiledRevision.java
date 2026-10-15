package dev.yggdrasil.core.engine;

import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.ConditionNode;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.FinalRule;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.profiling.CounterDefinition;
import dev.yggdrasil.core.profiling.PrecedentDefinition;
import dev.yggdrasil.core.resolver.FieldPath;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pre-compiled, immutable runtime plan for a {@link ModelRevision}.
 * <p>
 * Caching a {@code CompiledRevision} per active Champion avoids per-event sorting of rules,
 * severity-map reconstruction, and repeated field-path parsing on the hot path.
 */
public final class CompiledRevision {

    private final ModelRevision revision;
    private final List<Rule> orderedRules;
    private final List<FinalRule> orderedFinalRules;
    private final Map<String, Integer> decisionSeverity;
    private final Set<List<String>> indexFieldSets;

    private CompiledRevision(
        ModelRevision revision,
        List<Rule> orderedRules,
        List<FinalRule> orderedFinalRules,
        Map<String, Integer> decisionSeverity,
        Set<List<String>> indexFieldSets
    ) {
        this.revision = revision;
        this.orderedRules = orderedRules;
        this.orderedFinalRules = orderedFinalRules;
        this.decisionSeverity = decisionSeverity;
        this.indexFieldSets = indexFieldSets;
    }

    public static CompiledRevision compile(ModelRevision revision) {
        Objects.requireNonNull(revision, "revision must not be null");

        List<Rule> rules = new ArrayList<>(
            revision.rules().stream().filter(Objects::nonNull).toList()
        );
        rules.sort(Comparator.comparingInt(Rule::priority).reversed());

        List<FinalRule> finalRules = new ArrayList<>(
            revision.finalRules().stream().filter(Objects::nonNull).toList()
        );
        finalRules.sort(Comparator.comparingInt(FinalRule::priority).reversed());

        Map<String, Integer> severityMap = new HashMap<>();
        for (DecisionDefinition def : revision.decisions()) {
            if (def != null && def.code() != null) {
                severityMap.put(def.code(), def.severity());
            }
        }

        Set<List<String>> indexes = new LinkedHashSet<>();
        for (CounterDefinition counter : revision.counters()) {
            if (counter == null) {
                continue;
            }
            if (!counter.indexFields().isEmpty()) {
                indexes.add(counter.indexFields());
                counter.indexFields().forEach(FieldPath::parse);
            }
            FieldPath.parse(counter.valueField());
            warmConditionPaths(counter.filter());
        }

        for (PrecedentDefinition precedent : revision.precedents()) {
            if (precedent == null) {
                continue;
            }
            if (!precedent.indexFields().isEmpty()) {
                indexes.add(precedent.indexFields());
                precedent.indexFields().forEach(FieldPath::parse);
            }
            FieldPath.parse(precedent.targetField());
            warmConditionPaths(precedent.filter());
        }

        for (Rule rule : rules) {
            warmConditionPaths(rule.condition());
        }
        for (FinalRule finalRule : finalRules) {
            warmConditionPaths(finalRule.condition());
        }

        return new CompiledRevision(
            revision,
            List.copyOf(rules),
            List.copyOf(finalRules),
            Collections.unmodifiableMap(severityMap),
            Collections.unmodifiableSet(indexes)
        );
    }

    private static void warmConditionPaths(ConditionNode node) {
        if (node == null) {
            return;
        }
        switch (node) {
            case ConditionLeaf leaf -> {
                FieldPath.parse(leaf.field());
                if (leaf.usesFieldReference()) {
                    FieldPath.parse(leaf.valueField());
                }
            }
            case ConditionGroup group -> {
                for (ConditionNode child : group.children()) {
                    warmConditionPaths(child);
                }
            }
        }
    }

    public ModelRevision revision() {
        return revision;
    }

    public List<Rule> orderedRules() {
        return orderedRules;
    }

    public List<FinalRule> orderedFinalRules() {
        return orderedFinalRules;
    }

    public Map<String, Integer> decisionSeverity() {
        return decisionSeverity;
    }

    public int severityOf(String decisionCode) {
        return decisionSeverity.getOrDefault(decisionCode, 0);
    }

    public Set<List<String>> indexFieldSets() {
        return indexFieldSets;
    }
}
