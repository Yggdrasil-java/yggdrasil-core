package dev.yggdrasil.core.governance;

import dev.yggdrasil.core.model.AttributeDefinition;
import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.ConditionNode;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.FinalRule;
import dev.yggdrasil.core.model.LogicalOperator;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.model.operator.ReferenceListOperator;
import dev.yggdrasil.core.profiling.CounterDefinition;
import dev.yggdrasil.core.profiling.PrecedentDefinition;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Computes a semantic, object-keyed difference report ({@link RevisionDiffReport}) between two
 * {@link ModelRevision}s (equivalent to IBM Safer Payments' Model Revision Compare and Pre-Go-Live
 * Change Report).
 */
public final class ModelRevisionDiffer {

    public RevisionDiffReport diff(ModelRevision base, ModelRevision target) {
        Objects.requireNonNull(target, "target revision must not be null");
        boolean initialDeployment = (base == null);

        List<FieldChange> metadataChanges = diffMetadata(base, target);

        RevisionSectionDiff rulesDiff = diffSection(
            "rules",
            base == null ? List.of() : base.rules(),
            target.rules(),
            Rule::id,
            Rule::name,
            this::diffRuleFields
        );
        RevisionSectionDiff finalRulesDiff = diffSection(
            "finalRules",
            base == null ? List.of() : base.finalRules(),
            target.finalRules(),
            FinalRule::id,
            FinalRule::name,
            this::diffFinalRuleFields
        );
        RevisionSectionDiff countersDiff = diffSection(
            "counters",
            base == null ? List.of() : base.counters(),
            target.counters(),
            CounterDefinition::name,
            CounterDefinition::name,
            this::diffCounterFields
        );
        RevisionSectionDiff precedentsDiff = diffSection(
            "precedents",
            base == null ? List.of() : base.precedents(),
            target.precedents(),
            PrecedentDefinition::name,
            PrecedentDefinition::name,
            this::diffPrecedentFields
        );
        RevisionSectionDiff attributesDiff = diffSection(
            "attributes",
            base == null ? List.of() : base.attributes(),
            target.attributes(),
            AttributeDefinition::name,
            AttributeDefinition::label,
            this::diffAttributeFields
        );
        RevisionSectionDiff decisionsDiff = diffSection(
            "decisions",
            base == null ? List.of() : base.decisions(),
            target.decisions(),
            DecisionDefinition::code,
            DecisionDefinition::label,
            this::diffDecisionFields
        );

        List<RevisionSectionDiff> sections = List.of(
            rulesDiff,
            finalRulesDiff,
            countersDiff,
            precedentsDiff,
            attributesDiff,
            decisionsDiff
        );

        int addedCount = sections.stream().mapToInt(RevisionSectionDiff::addedCount).sum();
        int removedCount = sections.stream().mapToInt(RevisionSectionDiff::removedCount).sum();
        int modifiedCount = sections.stream().mapToInt(RevisionSectionDiff::modifiedCount).sum()
            + metadataChanges.size();
        int totalChanges = addedCount + removedCount + modifiedCount;

        Set<List<String>> baseIndexes = collectProfilingIndexes(base);
        Set<List<String>> targetIndexes = collectProfilingIndexes(target);
        List<List<String>> addedIndexes = targetIndexes.stream().filter(idx -> !baseIndexes.contains(idx)).toList();
        List<List<String>> removedIndexes = baseIndexes.stream().filter(idx -> !targetIndexes.contains(idx)).toList();

        Set<String> baseLists = collectReferencedLists(base);
        Set<String> targetLists = collectReferencedLists(target);
        List<String> addedLists = targetLists.stream().filter(list -> !baseLists.contains(list)).toList();
        List<String> removedLists = baseLists.stream().filter(list -> !targetLists.contains(list)).toList();

        boolean affectsLiveDecisions = initialDeployment
            || rulesDiff.hasChanges()
            || finalRulesDiff.hasChanges()
            || countersDiff.hasChanges()
            || precedentsDiff.hasChanges()
            || decisionsDiff.hasChanges()
            || metadataChanges.stream().anyMatch(fc ->
                "executionStrategy".equals(fc.fieldName())
                    || "defaultDecision".equals(fc.fieldName())
                    || "defaultOutput".equals(fc.fieldName()));

        RevisionImpactSummary impactSummary = new RevisionImpactSummary(
            totalChanges,
            addedCount,
            removedCount,
            modifiedCount,
            addedIndexes,
            removedIndexes,
            addedLists,
            removedLists,
            affectsLiveDecisions
        );

        return new RevisionDiffReport(
            base == null ? null : base.id(),
            base == null ? null : base.version(),
            target.id(),
            target.version(),
            target.key(),
            initialDeployment,
            totalChanges > 0,
            impactSummary,
            metadataChanges,
            sections
        );
    }

    private List<FieldChange> diffMetadata(ModelRevision base, ModelRevision target) {
        List<FieldChange> changes = new ArrayList<>();
        if (base == null) {
            addIfChanged(changes, "name", null, target.name());
            addIfChanged(changes, "description", null, target.description());
            addIfChanged(changes, "executionStrategy", null, target.executionStrategy());
            addIfChanged(changes, "defaultDecision", null, target.defaultDecision());
            if (!target.defaultOutput().isEmpty()) {
                addIfChanged(changes, "defaultOutput", null, target.defaultOutput());
            }
            return changes;
        }
        addIfChanged(changes, "name", base.name(), target.name());
        addIfChanged(changes, "description", base.description(), target.description());
        addIfChanged(changes, "executionStrategy", base.executionStrategy(), target.executionStrategy());
        addIfChanged(changes, "defaultDecision", base.defaultDecision(), target.defaultDecision());
        addIfChanged(changes, "defaultOutput", base.defaultOutput(), target.defaultOutput());
        return changes;
    }

    private <T> RevisionSectionDiff diffSection(
        String sectionName,
        List<T> baseItems,
        List<T> targetItems,
        Function<T, String> keyExtractor,
        Function<T, String> labelExtractor,
        BiFunction<T, T, List<FieldChange>> fieldDiffer
    ) {
        Map<String, T> baseById = indexByKey(baseItems, keyExtractor);
        Map<String, T> targetById = indexByKey(targetItems, keyExtractor);

        Set<String> orderedKeys = new LinkedHashSet<>();
        orderedKeys.addAll(targetById.keySet());
        orderedKeys.addAll(baseById.keySet());

        List<RevisionEntryDiff> entries = new ArrayList<>(orderedKeys.size());
        int added = 0;
        int removed = 0;
        int modified = 0;
        int unchanged = 0;

        for (String key : orderedKeys) {
            T before = baseById.get(key);
            T after = targetById.get(key);

            if (before == null && after != null) {
                added++;
                entries.add(new RevisionEntryDiff(
                    key,
                    safeLabel(labelExtractor.apply(after), key),
                    DiffChangeType.ADDED,
                    List.of(),
                    null,
                    after
                ));
            } else if (before != null && after == null) {
                removed++;
                entries.add(new RevisionEntryDiff(
                    key,
                    safeLabel(labelExtractor.apply(before), key),
                    DiffChangeType.REMOVED,
                    List.of(),
                    before,
                    null
                ));
            } else if (before != null) {
                List<FieldChange> changes = fieldDiffer.apply(before, after);
                if (changes.isEmpty()) {
                    unchanged++;
                    entries.add(new RevisionEntryDiff(
                        key,
                        safeLabel(labelExtractor.apply(after), key),
                        DiffChangeType.UNCHANGED,
                        List.of(),
                        before,
                        after
                    ));
                } else {
                    modified++;
                    entries.add(new RevisionEntryDiff(
                        key,
                        safeLabel(labelExtractor.apply(after), key),
                        DiffChangeType.MODIFIED,
                        changes,
                        before,
                        after
                    ));
                }
            }
        }

        return new RevisionSectionDiff(sectionName, added, removed, modified, unchanged, entries);
    }

    private List<FieldChange> diffRuleFields(Rule before, Rule after) {
        List<FieldChange> changes = new ArrayList<>();
        addIfChanged(changes, "name", before.name(), after.name());
        addIfChanged(changes, "description", before.description(), after.description());
        addIfChanged(changes, "priority", before.priority(), after.priority());
        addIfChanged(changes, "mode", before.mode(), after.mode());
        addIfChanged(changes, "validFrom", before.validFrom(), after.validFrom());
        addIfChanged(changes, "validUntil", before.validUntil(), after.validUntil());
        if (!Objects.equals(before.condition(), after.condition())) {
            changes.add(new FieldChange(
                "condition",
                describeCondition(before.condition()),
                describeCondition(after.condition())
            ));
        }
        addIfChanged(changes, "score", before.score(), after.score());
        addIfChanged(changes, "scoreMode", before.scoreMode(), after.scoreMode());
        addIfChanged(changes, "decision", before.decision(), after.decision());
        addIfChanged(changes, "reasonCodes", before.reasonCodes(), after.reasonCodes());
        addIfChanged(changes, "output", before.output(), after.output());
        return changes;
    }

    private List<FieldChange> diffFinalRuleFields(FinalRule before, FinalRule after) {
        List<FieldChange> changes = new ArrayList<>();
        addIfChanged(changes, "name", before.name(), after.name());
        addIfChanged(changes, "description", before.description(), after.description());
        addIfChanged(changes, "priority", before.priority(), after.priority());
        addIfChanged(changes, "enabled", before.enabled(), after.enabled());
        addIfChanged(changes, "validFrom", before.validFrom(), after.validFrom());
        addIfChanged(changes, "validUntil", before.validUntil(), after.validUntil());
        if (!Objects.equals(before.condition(), after.condition())) {
            changes.add(new FieldChange(
                "condition",
                describeCondition(before.condition()),
                describeCondition(after.condition())
            ));
        }
        addIfChanged(changes, "decision", before.decision(), after.decision());
        addIfChanged(changes, "reasonCodes", before.reasonCodes(), after.reasonCodes());
        addIfChanged(changes, "output", before.output(), after.output());
        return changes;
    }

    private List<FieldChange> diffCounterFields(CounterDefinition before, CounterDefinition after) {
        List<FieldChange> changes = new ArrayList<>();
        addIfChanged(changes, "description", before.description(), after.description());
        addIfChanged(changes, "indexFields", before.indexFields(), after.indexFields());
        addIfChanged(changes, "valueField", before.valueField(), after.valueField());
        addIfChanged(changes, "aggregation", before.aggregation(), after.aggregation());
        addIfChanged(changes, "windowSeconds", before.windowSeconds(), after.windowSeconds());
        addIfChanged(changes, "includeCurrentEvent", before.includeCurrentEvent(), after.includeCurrentEvent());
        if (!Objects.equals(before.filter(), after.filter())) {
            changes.add(new FieldChange(
                "filter",
                describeCondition(before.filter()),
                describeCondition(after.filter())
            ));
        }
        return changes;
    }

    private List<FieldChange> diffPrecedentFields(PrecedentDefinition before, PrecedentDefinition after) {
        List<FieldChange> changes = new ArrayList<>();
        addIfChanged(changes, "description", before.description(), after.description());
        addIfChanged(changes, "indexFields", before.indexFields(), after.indexFields());
        addIfChanged(changes, "targetField", before.targetField(), after.targetField());
        addIfChanged(changes, "operation", before.operation(), after.operation());
        addIfChanged(changes, "maxLookbackSeconds", before.maxLookbackSeconds(), after.maxLookbackSeconds());
        if (!Objects.equals(before.filter(), after.filter())) {
            changes.add(new FieldChange(
                "filter",
                describeCondition(before.filter()),
                describeCondition(after.filter())
            ));
        }
        return changes;
    }

    private List<FieldChange> diffAttributeFields(AttributeDefinition before, AttributeDefinition after) {
        List<FieldChange> changes = new ArrayList<>();
        addIfChanged(changes, "label", before.label(), after.label());
        addIfChanged(changes, "type", before.type(), after.type());
        addIfChanged(changes, "description", before.description(), after.description());
        addIfChanged(changes, "required", before.required(), after.required());
        addIfChanged(changes, "allowedValues", before.allowedValues(), after.allowedValues());
        return changes;
    }

    private List<FieldChange> diffDecisionFields(DecisionDefinition before, DecisionDefinition after) {
        List<FieldChange> changes = new ArrayList<>();
        addIfChanged(changes, "label", before.label(), after.label());
        addIfChanged(changes, "severity", before.severity(), after.severity());
        addIfChanged(changes, "color", before.color(), after.color());
        return changes;
    }

    private Set<List<String>> collectProfilingIndexes(ModelRevision revision) {
        Set<List<String>> indexes = new LinkedHashSet<>();
        if (revision == null) {
            return indexes;
        }
        for (CounterDefinition counter : revision.counters()) {
            if (counter != null && !counter.indexFields().isEmpty()) {
                indexes.add(counter.indexFields());
            }
        }
        for (PrecedentDefinition precedent : revision.precedents()) {
            if (precedent != null && !precedent.indexFields().isEmpty()) {
                indexes.add(precedent.indexFields());
            }
        }
        return indexes;
    }

    private Set<String> collectReferencedLists(ModelRevision revision) {
        Set<String> lists = new LinkedHashSet<>();
        if (revision == null) {
            return lists;
        }
        for (Rule rule : revision.rules()) {
            if (rule != null) {
                collectListsFromCondition(rule.condition(), lists);
            }
        }
        for (FinalRule finalRule : revision.finalRules()) {
            if (finalRule != null) {
                collectListsFromCondition(finalRule.condition(), lists);
            }
        }
        for (CounterDefinition counter : revision.counters()) {
            if (counter != null) {
                collectListsFromCondition(counter.filter(), lists);
            }
        }
        for (PrecedentDefinition precedent : revision.precedents()) {
            if (precedent != null) {
                collectListsFromCondition(precedent.filter(), lists);
            }
        }
        return lists;
    }

    private void collectListsFromCondition(ConditionNode node, Set<String> out) {
        if (node == null) {
            return;
        }
        if (node instanceof ConditionGroup group) {
            for (ConditionNode child : group.children()) {
                collectListsFromCondition(child, out);
            }
            return;
        }
        if (node instanceof ConditionLeaf leaf && leaf.operator() instanceof ReferenceListOperator) {
            if (leaf.value() instanceof CharSequence seq && !seq.toString().isBlank()) {
                out.add(seq.toString().trim());
            }
        }
    }

    private static String describeCondition(ConditionNode node) {
        if (node == null) {
            return null;
        }
        if (node instanceof ConditionLeaf leaf) {
            String opCode = leaf.operator() == null ? "?" : leaf.operator().code();
            if (leaf.usesFieldReference()) {
                String factor = leaf.valueFactor() != null ? " * " + leaf.valueFactor() : "";
                return leaf.field() + " " + opCode + " @" + leaf.valueField() + factor;
            }
            if (leaf.operator() != null && !leaf.operator().requiresValue()) {
                return leaf.field() + " " + opCode;
            }
            return leaf.field() + " " + opCode + " " + leaf.value();
        }
        if (node instanceof ConditionGroup group) {
            List<String> parts = group.children().stream()
                .map(ModelRevisionDiffer::describeCondition)
                .filter(Objects::nonNull)
                .toList();
            if (group.operator() == LogicalOperator.NOT) {
                return "NOT (" + String.join(" AND ", parts) + ")";
            }
            return "(" + String.join(" " + group.operator() + " ", parts) + ")";
        }
        return node.toString();
    }

    private <T> Map<String, T> indexByKey(List<T> items, Function<T, String> keyExtractor) {
        Map<String, T> map = new LinkedHashMap<>();
        if (items == null) {
            return map;
        }
        int anonymous = 0;
        for (T item : items) {
            if (item == null) {
                continue;
            }
            String key = keyExtractor.apply(item);
            if (key == null || key.isBlank()) {
                key = "<unnamed-" + (++anonymous) + ">";
            }
            map.put(key, item);
        }
        return map;
    }

    private static void addIfChanged(List<FieldChange> changes, String fieldName, Object before, Object after) {
        if (!Objects.equals(before, after)) {
            changes.add(new FieldChange(fieldName, before, after));
        }
    }

    private static String safeLabel(String label, String fallback) {
        return (label == null || label.isBlank()) ? fallback : label;
    }
}
