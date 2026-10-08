package dev.yggdrasil.core.evaluator;

import dev.yggdrasil.core.engine.ConditionTrace;
import dev.yggdrasil.core.engine.GroupTrace;
import dev.yggdrasil.core.engine.LeafTrace;
import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.ConditionNode;
import dev.yggdrasil.core.resolver.FactContext;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Shared condition-tree evaluator used by both {@link dev.yggdrasil.core.engine.RuleEngine}
 * and {@link dev.yggdrasil.core.profiling.ProfilingEngine}.
 * <p>
 * Provides both {@link #evaluate} (returning a full {@link ConditionTrace} tree for debugging/UI)
 * and {@link #matches} (zero-trace allocation fast path for high-throughput production traffic
 * and counter/precedent filters).
 */
public final class ConditionEvaluator {

    private final OperatorRegistry operatorRegistry;

    public ConditionEvaluator(OperatorRegistry operatorRegistry) {
        this.operatorRegistry = Objects.requireNonNull(operatorRegistry, "operatorRegistry must not be null");
    }

    /**
     * Fast-path evaluation returning only a boolean outcome with zero {@link ConditionTrace} allocations.
     */
    public boolean matches(ConditionNode node, FactContext facts, EvaluationContext evalContext) {
        if (node == null) {
            return false;
        }
        return switch (node) {
            case ConditionLeaf leaf -> matchesLeaf(leaf, facts, evalContext);
            case ConditionGroup group -> matchesGroup(group, facts, evalContext);
        };
    }

    /**
     * Full-trace evaluation capturing every evaluated leaf's actual and expected values.
     */
    public ConditionTrace evaluate(ConditionNode node, FactContext facts, EvaluationContext evalContext) {
        if (node == null) {
            return null;
        }
        return switch (node) {
            case ConditionLeaf leaf -> evaluateLeaf(leaf, facts, evalContext);
            case ConditionGroup group -> evaluateGroup(group, facts, evalContext);
        };
    }

    private boolean matchesLeaf(ConditionLeaf leaf, FactContext facts, EvaluationContext evalContext) {
        Object actualValue = facts.resolve(leaf.field());
        Object expectedValue = resolveExpectedValue(leaf, facts);
        OperatorEvaluator evaluator = operatorRegistry.get(leaf.operator());
        return evaluator.evaluate(actualValue, expectedValue, evalContext);
    }

    private boolean matchesGroup(ConditionGroup group, FactContext facts, EvaluationContext evalContext) {
        List<ConditionNode> children = group.children();
        if (group.operator() == null || children.isEmpty()) {
            return false;
        }
        return switch (group.operator()) {
            case AND -> {
                for (ConditionNode child : children) {
                    if (!matches(child, facts, evalContext)) {
                        yield false;
                    }
                }
                yield true;
            }
            case OR -> {
                for (ConditionNode child : children) {
                    if (matches(child, facts, evalContext)) {
                        yield true;
                    }
                }
                yield false;
            }
            case NOT -> !matches(children.get(0), facts, evalContext);
        };
    }

    private LeafTrace evaluateLeaf(ConditionLeaf leaf, FactContext facts, EvaluationContext evalContext) {
        Object actualValue = facts.resolve(leaf.field());
        Object expectedValue = resolveExpectedValue(leaf, facts);

        OperatorEvaluator evaluator = operatorRegistry.get(leaf.operator());
        boolean matched = evaluator.evaluate(actualValue, expectedValue, evalContext);

        return new LeafTrace(
            leaf.field(),
            leaf.operator(),
            actualValue,
            expectedValue,
            leaf.valueField(),
            matched
        );
    }

    private Object resolveExpectedValue(ConditionLeaf leaf, FactContext facts) {
        if (!leaf.usesFieldReference()) {
            return leaf.value();
        }
        Object resolved = facts.resolve(leaf.valueField());
        Double factor = leaf.valueFactor();
        if (factor != null && resolved instanceof Number num) {
            BigDecimal base = DefaultOperators.toBigDecimal(num);
            if (base != null && Double.isFinite(factor)) {
                return base.multiply(BigDecimal.valueOf(factor)).stripTrailingZeros();
            }
        }
        return resolved;
    }

    private GroupTrace evaluateGroup(ConditionGroup group, FactContext facts, EvaluationContext evalContext) {
        List<ConditionNode> children = group.children();
        if (group.operator() == null || children.isEmpty()) {
            return new GroupTrace(group.operator(), false, List.of());
        }

        List<ConditionTrace> childTraces = new ArrayList<>(children.size());

        boolean matched = switch (group.operator()) {
            case AND -> {
                boolean allMatched = true;
                for (ConditionNode child : children) {
                    ConditionTrace trace = evaluate(child, facts, evalContext);
                    if (trace != null) {
                        childTraces.add(trace);
                    }
                    if (trace == null || !trace.matched()) {
                        allMatched = false;
                        break;
                    }
                }
                yield allMatched;
            }
            case OR -> {
                boolean anyMatched = false;
                for (ConditionNode child : children) {
                    ConditionTrace trace = evaluate(child, facts, evalContext);
                    if (trace != null) {
                        childTraces.add(trace);
                    }
                    if (trace != null && trace.matched()) {
                        anyMatched = true;
                        break;
                    }
                }
                yield anyMatched;
            }
            case NOT -> {
                ConditionTrace trace = evaluate(children.get(0), facts, evalContext);
                if (trace != null) {
                    childTraces.add(trace);
                }
                yield trace != null && !trace.matched();
            }
        };

        return new GroupTrace(group.operator(), matched, childTraces);
    }
}
