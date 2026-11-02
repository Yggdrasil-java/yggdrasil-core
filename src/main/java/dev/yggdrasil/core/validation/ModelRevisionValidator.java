package dev.yggdrasil.core.validation;

import dev.yggdrasil.core.evaluator.NetworkAndGeoOperators;
import dev.yggdrasil.core.evaluator.TemporalOperators;
import dev.yggdrasil.core.evaluator.TextOperators;
import dev.yggdrasil.core.model.AttributeDefinition;
import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.ConditionNode;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.FinalRule;
import dev.yggdrasil.core.model.LogicalOperator;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.model.operator.Operator;
import dev.yggdrasil.core.profiling.CounterDefinition;
import dev.yggdrasil.core.profiling.PrecedentDefinition;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Validates {@link ModelRevision} definitions (attributes, decisions, counters, precedents,
 * rules, final rules, and condition tree depth) before saving or promoting a Challenger.
 */
public final class ModelRevisionValidator {

    public static final int DEFAULT_MAX_CONDITION_DEPTH = 16;

    private static final Pattern KEY_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]+$");

    private final int maxConditionDepth;

    public ModelRevisionValidator() {
        this(DEFAULT_MAX_CONDITION_DEPTH);
    }

    public ModelRevisionValidator(int maxConditionDepth) {
        if (maxConditionDepth < 1) {
            throw new IllegalArgumentException("maxConditionDepth must be >= 1");
        }
        this.maxConditionDepth = maxConditionDepth;
    }

    public int maxConditionDepth() {
        return maxConditionDepth;
    }

    public ValidationResult validate(ModelRevision revision) {
        List<ValidationError> errors = new ArrayList<>();

        if (revision == null) {
            errors.add(new ValidationError("$", "ModelRevision must not be null"));
            return new ValidationResult(errors);
        }

        if (isBlank(revision.id())) {
            errors.add(new ValidationError("id", "Revision id must not be blank"));
        }

        if (isBlank(revision.mandatorId())) {
            errors.add(new ValidationError("mandatorId", "Mandator id must not be blank"));
        } else if (!KEY_PATTERN.matcher(revision.mandatorId()).matches()) {
            errors.add(new ValidationError("mandatorId", "Mandator id must match ^[a-zA-Z0-9._-]+$"));
        }

        if (isBlank(revision.key())) {
            errors.add(new ValidationError("key", "Revision key must not be blank"));
        } else if (!KEY_PATTERN.matcher(revision.key()).matches()) {
            errors.add(new ValidationError("key", "Revision key must match ^[a-zA-Z0-9._-]+$"));
        }

        if (isBlank(revision.name())) {
            errors.add(new ValidationError("name", "Revision name must not be blank"));
        }

        if (revision.version() < 1) {
            errors.add(new ValidationError("version", "Revision version must be >= 1"));
        }

        validateAttributes(revision.attributes(), errors);
        Set<String> validDecisions = validateDecisions(revision, errors);
        Set<String> derivedNames = new HashSet<>();
        validateCounters(revision.counters(), derivedNames, errors);
        validatePrecedents(revision.precedents(), derivedNames, errors);
        validateRules(revision.rules(), validDecisions, errors);
        validateFinalRules(revision.finalRules(), validDecisions, errors);

        return new ValidationResult(errors);
    }

    private void validateAttributes(List<AttributeDefinition> attributes, List<ValidationError> errors) {
        Set<String> seenNames = new HashSet<>();
        for (int i = 0; i < attributes.size(); i++) {
            String path = "attributes[" + i + "]";
            AttributeDefinition attr = attributes.get(i);
            if (attr == null) {
                errors.add(new ValidationError(path, "AttributeDefinition must not be null"));
                continue;
            }
            if (isBlank(attr.name())) {
                errors.add(new ValidationError(path + ".name", "Attribute name must not be blank"));
            } else if (!seenNames.add(attr.name())) {
                errors.add(new ValidationError(path + ".name", "Duplicate attribute name: " + attr.name()));
            }
            if (attr.type() == null) {
                errors.add(new ValidationError(path + ".type", "Attribute type must not be null"));
            }
        }
    }

    private Set<String> validateDecisions(ModelRevision revision, List<ValidationError> errors) {
        Set<String> codes = new HashSet<>();
        List<DecisionDefinition> decisions = revision.decisions();
        for (int i = 0; i < decisions.size(); i++) {
            String path = "decisions[" + i + "]";
            DecisionDefinition def = decisions.get(i);
            if (def == null) {
                errors.add(new ValidationError(path, "DecisionDefinition must not be null"));
                continue;
            }
            if (isBlank(def.code())) {
                errors.add(new ValidationError(path + ".code", "Decision code must not be blank"));
            } else if (!codes.add(def.code())) {
                errors.add(new ValidationError(path + ".code", "Duplicate decision code: " + def.code()));
            }
        }

        if (!codes.isEmpty() && !isBlank(revision.defaultDecision()) && !codes.contains(revision.defaultDecision())) {
            errors.add(new ValidationError("defaultDecision", "Unknown defaultDecision: " + revision.defaultDecision()));
        }
        return codes;
    }

    private void validateCounters(
        List<CounterDefinition> counters,
        Set<String> derivedNames,
        List<ValidationError> errors
    ) {
        for (int i = 0; i < counters.size(); i++) {
            String path = "counters[" + i + "]";
            CounterDefinition counter = counters.get(i);
            if (counter == null) {
                errors.add(new ValidationError(path, "CounterDefinition must not be null"));
                continue;
            }
            if (isBlank(counter.name())) {
                errors.add(new ValidationError(path + ".name", "Counter name must not be blank"));
            } else if (!derivedNames.add(counter.name())) {
                errors.add(new ValidationError(path + ".name", "Duplicate derived attribute name: " + counter.name()));
            }
            validateIndexFields(counter.indexFields(), path + ".indexFields", errors);
            if (counter.aggregation() == null) {
                errors.add(new ValidationError(path + ".aggregation", "Counter aggregation must not be null"));
            } else if (counter.aggregation().requiresValueField() && isBlank(counter.valueField())) {
                errors.add(new ValidationError(
                    path + ".valueField",
                    "Counter aggregation " + counter.aggregation() + " requires a non-blank valueField"
                ));
            }
            if (counter.windowSeconds() <= 0) {
                errors.add(new ValidationError(path + ".windowSeconds", "Counter windowSeconds must be > 0"));
            }
            if (counter.filter() != null) {
                validateCondition(counter.filter(), path + ".filter", 1, errors);
            }
        }
    }

    private void validatePrecedents(
        List<PrecedentDefinition> precedents,
        Set<String> derivedNames,
        List<ValidationError> errors
    ) {
        for (int i = 0; i < precedents.size(); i++) {
            String path = "precedents[" + i + "]";
            PrecedentDefinition precedent = precedents.get(i);
            if (precedent == null) {
                errors.add(new ValidationError(path, "PrecedentDefinition must not be null"));
                continue;
            }
            if (isBlank(precedent.name())) {
                errors.add(new ValidationError(path + ".name", "Precedent name must not be blank"));
            } else if (!derivedNames.add(precedent.name())) {
                errors.add(new ValidationError(path + ".name", "Duplicate derived attribute name: " + precedent.name()));
            }
            validateIndexFields(precedent.indexFields(), path + ".indexFields", errors);
            if (precedent.operation() == null) {
                errors.add(new ValidationError(path + ".operation", "Precedent operation must not be null"));
            } else if (precedent.operation().requiresTargetField() && isBlank(precedent.targetField())) {
                errors.add(new ValidationError(
                    path + ".targetField",
                    "Precedent operation " + precedent.operation() + " requires a non-blank targetField"
                ));
            }
            if (precedent.maxLookbackSeconds() != null && precedent.maxLookbackSeconds() <= 0) {
                errors.add(new ValidationError(path + ".maxLookbackSeconds", "Precedent maxLookbackSeconds must be > 0"));
            }
            if (precedent.filter() != null) {
                validateCondition(precedent.filter(), path + ".filter", 1, errors);
            }
        }
    }

    private void validateIndexFields(List<String> indexFields, String path, List<ValidationError> errors) {
        if (indexFields == null || indexFields.isEmpty()) {
            errors.add(new ValidationError(path, "indexFields must contain at least one field"));
            return;
        }
        for (int i = 0; i < indexFields.size(); i++) {
            if (isBlank(indexFields.get(i))) {
                errors.add(new ValidationError(path + "[" + i + "]", "Index field must not be blank"));
            }
        }
    }

    private void validateRules(List<Rule> rules, Set<String> validDecisions, List<ValidationError> errors) {
        Set<String> seenRuleIds = new HashSet<>();
        for (int i = 0; i < rules.size(); i++) {
            String path = "rules[" + i + "]";
            Rule rule = rules.get(i);
            if (rule == null) {
                errors.add(new ValidationError(path, "Rule must not be null"));
                continue;
            }
            if (isBlank(rule.id())) {
                errors.add(new ValidationError(path + ".id", "Rule id must not be blank"));
            } else if (!seenRuleIds.add(rule.id())) {
                errors.add(new ValidationError(path + ".id", "Duplicate rule id: " + rule.id()));
            }
            if (isBlank(rule.name())) {
                errors.add(new ValidationError(path + ".name", "Rule name must not be blank"));
            }
            if (!validDecisions.isEmpty() && !isBlank(rule.decision()) && !validDecisions.contains(rule.decision())) {
                errors.add(new ValidationError(path + ".decision", "Unknown decision code: " + rule.decision()));
            }
            if (rule.validFrom() != null && rule.validUntil() != null && rule.validFrom().isAfter(rule.validUntil())) {
                errors.add(new ValidationError(path + ".validFrom", "Rule validFrom must not be after validUntil"));
            }
            if (rule.condition() == null) {
                errors.add(new ValidationError(path + ".condition", "Rule condition must not be null"));
            } else {
                validateCondition(rule.condition(), path + ".condition", 1, errors);
            }
        }
    }

    private void validateFinalRules(List<FinalRule> finalRules, Set<String> validDecisions, List<ValidationError> errors) {
        Set<String> seenIds = new HashSet<>();
        for (int i = 0; i < finalRules.size(); i++) {
            String path = "finalRules[" + i + "]";
            FinalRule rule = finalRules.get(i);
            if (rule == null) {
                errors.add(new ValidationError(path, "FinalRule must not be null"));
                continue;
            }
            if (isBlank(rule.id())) {
                errors.add(new ValidationError(path + ".id", "FinalRule id must not be blank"));
            } else if (!seenIds.add(rule.id())) {
                errors.add(new ValidationError(path + ".id", "Duplicate finalRule id: " + rule.id()));
            }
            if (isBlank(rule.name())) {
                errors.add(new ValidationError(path + ".name", "FinalRule name must not be blank"));
            }
            if (!validDecisions.isEmpty() && !isBlank(rule.decision()) && !validDecisions.contains(rule.decision())) {
                errors.add(new ValidationError(path + ".decision", "Unknown decision code: " + rule.decision()));
            }
            if (rule.validFrom() != null && rule.validUntil() != null && rule.validFrom().isAfter(rule.validUntil())) {
                errors.add(new ValidationError(path + ".validFrom", "FinalRule validFrom must not be after validUntil"));
            }
            if (rule.condition() == null) {
                errors.add(new ValidationError(path + ".condition", "FinalRule condition must not be null"));
            } else {
                validateCondition(rule.condition(), path + ".condition", 1, errors);
            }
        }
    }

    private void validateCondition(ConditionNode node, String path, int depth, List<ValidationError> errors) {
        if (node == null) {
            errors.add(new ValidationError(path, "Condition node must not be null"));
            return;
        }
        if (depth > maxConditionDepth) {
            errors.add(new ValidationError(
                path,
                "Condition tree exceeds maximum allowed depth of " + maxConditionDepth
            ));
            return;
        }
        switch (node) {
            case ConditionGroup group -> validateGroup(group, path, depth, errors);
            case ConditionLeaf leaf -> validateLeaf(leaf, path, errors);
        }
    }

    private void validateGroup(ConditionGroup group, String path, int depth, List<ValidationError> errors) {
        if (group.operator() == null) {
            errors.add(new ValidationError(path + ".operator", "Logical operator must not be null"));
        }
        List<ConditionNode> children = group.children();
        if (children.isEmpty()) {
            errors.add(new ValidationError(path + ".children", "Condition group must have at least one child"));
            return;
        }
        if (group.operator() == LogicalOperator.NOT && children.size() != 1) {
            errors.add(new ValidationError(path + ".children", "NOT group must have exactly one child"));
        }
        for (int i = 0; i < children.size(); i++) {
            validateCondition(children.get(i), path + ".children[" + i + "]", depth + 1, errors);
        }
    }

    private void validateLeaf(ConditionLeaf leaf, String path, List<ValidationError> errors) {
        if (isBlank(leaf.field())) {
            errors.add(new ValidationError(path + ".field", "Condition field must not be blank"));
        }
        Operator op = leaf.operator();
        if (op == null) {
            errors.add(new ValidationError(path + ".operator", "Condition operator must not be null"));
            return;
        }

        if (leaf.valueFactor() != null) {
            if (!leaf.usesFieldReference()) {
                errors.add(new ValidationError(path + ".valueFactor", "valueFactor can only be used together with valueField"));
            } else if (!Double.isFinite(leaf.valueFactor())) {
                errors.add(new ValidationError(path + ".valueFactor", "valueFactor must be a finite number"));
            }
        }

        if (leaf.usesFieldReference()) {
            if (op.isRangeOperator()) {
                errors.add(new ValidationError(path + ".valueField", op + " operator does not support a single valueField"));
            }
            return;
        }

        if (op.requiresValue() && leaf.value() == null) {
            errors.add(new ValidationError(path + ".value", "Operator " + op.code() + " requires a non-null value or valueField"));
            return;
        }

        validateExpectedByKind(op, leaf.value(), path + ".value", errors);
    }

    private void validateExpectedByKind(Operator op, Object value, String path, List<ValidationError> errors) {
        switch (op.expectedValueKind()) {
            case NONE, SCALAR -> { }
            case NON_ZERO_NUMBER -> {
                if (!(value instanceof Number num) || num.doubleValue() == 0.0 || !Double.isFinite(num.doubleValue())) {
                    errors.add(new ValidationError(path, op.code() + " operator requires a non-zero finite number"));
                }
            }
            case RANGE -> {
                if (toList(value).size() != 2) {
                    errors.add(new ValidationError(path, op.code() + " operator requires a 2-element list/array [min, max]"));
                }
            }
            case DATE_RANGE -> {
                List<Object> bounds = toList(value);
                if (bounds.size() != 2) {
                    errors.add(new ValidationError(path, op.code() + " operator requires a 2-element list/array [min, max]"));
                } else if (TemporalOperators.parseInstant(bounds.get(0)) == null || TemporalOperators.parseInstant(bounds.get(1)) == null) {
                    errors.add(new ValidationError(path, "BETWEEN_DATES bounds must be valid ISO-8601 dates/instants"));
                }
            }
            case TIME_OF_DAY_RANGE -> {
                List<Object> bounds = toList(value);
                if (bounds.size() != 2) {
                    errors.add(new ValidationError(path, op.code() + " operator requires a 2-element list/array [min, max]"));
                } else if (!TemporalOperators.isValidTimeOfDay(bounds.get(0)) || !TemporalOperators.isValidTimeOfDay(bounds.get(1))) {
                    errors.add(new ValidationError(path, "TIME_OF_DAY_BETWEEN bounds must be valid HH:mm time values"));
                }
            }
            case COLLECTION -> {
                if (collectionSize(value) < 0) {
                    errors.add(new ValidationError(path, op.code() + " operator requires a list or array value"));
                }
            }
            case DAY_OF_WEEK_COLLECTION -> {
                if (collectionSize(value) < 0) {
                    errors.add(new ValidationError(path, op.code() + " operator requires a list or array value"));
                } else {
                    List<Object> days = toList(value);
                    if (days.isEmpty()) {
                        errors.add(new ValidationError(path, "DAY_OF_WEEK_IN requires at least one day of week"));
                    } else {
                        for (Object day : days) {
                            if (!TemporalOperators.isValidDayOfWeek(day)) {
                                errors.add(new ValidationError(path, "Invalid day of week: " + day));
                            }
                        }
                    }
                }
            }
            case REGEX -> {
                try {
                    Pattern.compile(value.toString());
                } catch (PatternSyntaxException e) {
                    errors.add(new ValidationError(path, "Invalid regex pattern: " + e.getDescription()));
                }
            }
            case FUZZY_TARGET -> {
                if (!TextOperators.isValidFuzzyExpected(value)) {
                    errors.add(new ValidationError(
                        path,
                        "FUZZY_MATCH operator requires a non-blank target string and optional minSimilarity in [0.0, 1.0]"
                    ));
                }
            }
            case REFERENCE_LIST_NAME -> {
                if (!(value instanceof CharSequence seq) || seq.toString().isBlank()) {
                    errors.add(new ValidationError(path, op.code() + " operator requires a non-blank masterdata list name"));
                }
            }
            case DURATION -> {
                if (TemporalOperators.parseDuration(value) == null) {
                    errors.add(new ValidationError(
                        path,
                        op.code() + " operator requires a non-negative duration (seconds, ISO-8601 like PT30M/P7D, or shorthand like 30m/7d)"
                    ));
                }
            }
            case CIDR_OR_LIST -> validateCidrExpected(value, path, errors);
            case GEOLOCATION_TARGET -> {
                if (!NetworkAndGeoOperators.isValidGeoTarget(value)) {
                    errors.add(new ValidationError(
                        path,
                        op.code() + " operator requires valid target coordinates and non-negative km radius"
                    ));
                }
            }
        }
    }

    private List<Object> toList(Object value) {
        if (value instanceof Collection<?> col) {
            return new ArrayList<>(col);
        }
        if (value != null && value.getClass().isArray()) {
            int len = Array.getLength(value);
            List<Object> list = new ArrayList<>(len);
            for (int i = 0; i < len; i++) {
                list.add(Array.get(value, i));
            }
            return list;
        }
        return List.of();
    }

    private void validateCidrExpected(Object value, String path, List<ValidationError> errors) {
        if (value instanceof CharSequence seq) {
            if (!NetworkAndGeoOperators.isValidCidr(seq.toString())) {
                errors.add(new ValidationError(path, "Invalid CIDR notation: " + seq));
            }
            return;
        }
        if (value instanceof Collection<?> col) {
            if (col.isEmpty()) {
                errors.add(new ValidationError(path, "CIDR list must not be empty"));
                return;
            }
            for (Object item : col) {
                if (!(item instanceof CharSequence seq) || !NetworkAndGeoOperators.isValidCidr(seq.toString())) {
                    errors.add(new ValidationError(path, "Invalid CIDR notation in list: " + item));
                }
            }
            return;
        }
        errors.add(new ValidationError(path, "CIDR operator requires a CIDR string or list of CIDR strings"));
    }

    private int collectionSize(Object value) {
        if (value instanceof Collection<?> col) {
            return col.size();
        }
        if (value != null && value.getClass().isArray()) {
            return Array.getLength(value);
        }
        return -1;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
