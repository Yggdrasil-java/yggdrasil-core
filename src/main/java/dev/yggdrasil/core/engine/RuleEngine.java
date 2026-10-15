package dev.yggdrasil.core.engine;

import dev.yggdrasil.core.concurrency.VirtualExecutors;
import dev.yggdrasil.core.evaluator.ConditionEvaluator;
import dev.yggdrasil.core.evaluator.EvaluationContext;
import dev.yggdrasil.core.evaluator.OperatorRegistry;
import dev.yggdrasil.core.masterdata.ListProvider;
import dev.yggdrasil.core.model.ExecutionStrategy;
import dev.yggdrasil.core.model.FinalRule;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.model.RuleMode;
import dev.yggdrasil.core.model.ScoreMode;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.profiling.EventStore;
import dev.yggdrasil.core.profiling.ProfilingEngine;
import dev.yggdrasil.core.resolver.FactContext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;

/**
 * Real-time decision and scoring engine inspired by IBM Safer Payments.
 * <p>
 * Evaluation pipeline:
 * <ol>
 *   <li>Behavioral profiling: compute {@code counters} (sliding time windows) and {@code precedents} (prior events)</li>
 *   <li>Standard rule evaluation: compute accumulated {@code score}, {@code reasonCodes}, highest-severity {@code decision}, and {@code output}</li>
 *   <li>Final rule evaluation: apply post-scoring thresholds/overrides using {@code _score}, {@code _decision}, {@code _matchedRuleCount}, and {@code _reasonCodes}</li>
 *   <li>Fallback: apply {@code defaultDecision} and {@code defaultOutput} when unresolved</li>
 *   <li>History recording: optionally persist the event in {@link EventStore} for future profiling</li>
 * </ol>
 */
public final class RuleEngine {

    private final OperatorRegistry operatorRegistry;
    private final ConditionEvaluator conditionEvaluator;
    private final ProfilingEngine profilingEngine;
    private final ListProvider listProvider;
    private final EventStore eventStore;

    public RuleEngine() {
        this(OperatorRegistry.withDefaults(), ListProvider.empty(), EventStore.inMemory());
    }

    public RuleEngine(OperatorRegistry operatorRegistry, ListProvider listProvider, EventStore eventStore) {
        this.operatorRegistry = Objects.requireNonNull(operatorRegistry, "operatorRegistry must not be null");
        this.conditionEvaluator = new ConditionEvaluator(this.operatorRegistry);
        this.profilingEngine = new ProfilingEngine(this.conditionEvaluator);
        this.listProvider = listProvider == null ? ListProvider.empty() : listProvider;
        this.eventStore = eventStore == null ? EventStore.inMemory() : eventStore;
    }

    public static Builder builder() {
        return new Builder();
    }

    public OperatorRegistry operatorRegistry() {
        return operatorRegistry;
    }

    public ListProvider listProvider() {
        return listProvider;
    }

    public EventStore eventStore() {
        return eventStore;
    }

    /**
     * Pre-compiles a {@link ModelRevision} for low-latency repeated evaluations and
     * pre-registers its counter/precedent entity indexes in the configured {@link EventStore}.
     */
    public CompiledRevision compile(ModelRevision revision) {
        CompiledRevision compiled = CompiledRevision.compile(revision);
        for (List<String> indexFields : compiled.indexFieldSets()) {
            eventStore.registerIndex(revision.mandatorId(), indexFields);
        }
        return compiled;
    }

    /**
     * Stateless evaluation convenience method (does not record the event into {@link EventStore}).
     */
    public EvaluationResult evaluate(ModelRevision revision, Map<String, Object> facts) {
        Objects.requireNonNull(revision, "revision must not be null");
        EventRecord event = EventRecord.of(revision.mandatorId(), facts);
        return evaluate(CompiledRevision.compile(revision), event, EvaluationOptions.sandbox());
    }

    /**
     * Evaluates an event with full trace and records it into {@link EventStore}.
     */
    public EvaluationResult evaluate(ModelRevision revision, EventRecord event) {
        return evaluate(CompiledRevision.compile(revision), event, EvaluationOptions.defaults());
    }

    /**
     * Evaluates an event with explicit history recording control and full trace.
     */
    public EvaluationResult evaluate(ModelRevision revision, EventRecord event, boolean recordEvent) {
        return evaluate(CompiledRevision.compile(revision), event, new EvaluationOptions(recordEvent, TraceLevel.FULL));
    }

    /**
     * Evaluates a pre-compiled revision with default options (record event + full trace).
     */
    public EvaluationResult evaluate(CompiledRevision compiled, EventRecord event) {
        return evaluate(compiled, event, EvaluationOptions.defaults());
    }

    /**
     * Evaluates a pre-compiled revision with explicit {@link EvaluationOptions} (e.g. {@link TraceLevel#NONE}).
     */
    public EvaluationResult evaluate(CompiledRevision compiled, EventRecord event, EvaluationOptions options) {
        return evaluateWith(compiled, event, this.eventStore, this.listProvider, options);
    }

    /**
     * Evaluates a batch of events sequentially in a single call (preserving chronological
     * profiling side effects when {@code options.recordEvent()} is {@code true}).
     */
    public List<EvaluationResult> evaluateBatch(
        CompiledRevision compiled,
        List<EventRecord> events,
        EvaluationOptions options
    ) {
        Objects.requireNonNull(compiled, "compiled revision must not be null");
        if (events == null || events.isEmpty()) {
            return List.of();
        }
        List<EvaluationResult> results = new ArrayList<>(events.size());
        for (EventRecord event : events) {
            if (event != null) {
                results.add(evaluate(compiled, event, options));
            }
        }
        return List.copyOf(results);
    }

    /**
     * Evaluates a batch of independent events concurrently on bounded Java 25 Virtual Threads,
     * preserving input order.
     * <p>
     * Requires {@code options.recordEvent() == false} so concurrent tasks never race on
     * chronological counter/precedent writes; use {@link #evaluateBatch} when sequential
     * history recording is required.
     */
    public List<EvaluationResult> evaluateBatchConcurrent(
        CompiledRevision compiled,
        List<EventRecord> events,
        EvaluationOptions options,
        int maxConcurrency
    ) {
        Objects.requireNonNull(compiled, "compiled revision must not be null");
        EvaluationOptions effectiveOptions = options == null ? EvaluationOptions.sandbox() : options;
        if (effectiveOptions.recordEvent()) {
            throw new IllegalArgumentException(
                "evaluateBatchConcurrent requires recordEvent=false to avoid profiling order races; "
                    + "use sequential evaluateBatch for stateful event recording"
            );
        }
        if (events == null || events.isEmpty()) {
            return List.of();
        }

        List<Callable<EvaluationResult>> tasks = new ArrayList<>(events.size());
        for (EventRecord event : events) {
            if (event != null) {
                tasks.add(() -> evaluate(compiled, event, effectiveOptions));
            }
        }
        return List.copyOf(VirtualExecutors.runAll(tasks, maxConcurrency));
    }

    /**
     * Evaluates an event using explicit store/list overrides (used by isolated simulations).
     */
    public EvaluationResult evaluateWith(
        ModelRevision revision,
        EventRecord event,
        EventStore activeEventStore,
        ListProvider activeListProvider,
        boolean recordEvent
    ) {
        return evaluateWith(
            CompiledRevision.compile(revision),
            event,
            activeEventStore,
            activeListProvider,
            new EvaluationOptions(recordEvent, TraceLevel.FULL)
        );
    }

    /**
     * Full-control evaluation entry point using a pre-compiled revision and explicit store/list/options.
     */
    public EvaluationResult evaluateWith(
        CompiledRevision compiled,
        EventRecord event,
        EventStore activeEventStore,
        ListProvider activeListProvider,
        EvaluationOptions options
    ) {
        Objects.requireNonNull(compiled, "compiled revision must not be null");
        Objects.requireNonNull(event, "event must not be null");

        EvaluationOptions effectiveOptions = options == null ? EvaluationOptions.defaults() : options;
        ModelRevision revision = compiled.revision();
        long totalStartNanos = System.nanoTime();

        String mandatorId = resolveMandatorId(revision, event);
        EvaluationContext evalContext = new EvaluationContext(mandatorId, activeListProvider, event.timestamp());

        // 1. Behavioral Profiling (Counters & Precedents) + built-in event metadata
        Map<String, Object> derivedAttributes = profilingEngine.computeDerivedAttributes(
            event,
            revision.counters(),
            revision.precedents(),
            activeEventStore,
            evalContext
        );
        Map<String, Object> runtimeOverlay = new LinkedHashMap<>(derivedAttributes.size() + 3);
        runtimeOverlay.put("_eventId", event.eventId());
        runtimeOverlay.put("_mandatorId", mandatorId);
        runtimeOverlay.put("_timestamp", event.timestamp());
        runtimeOverlay.putAll(derivedAttributes);
        FactContext enrichedFacts = FactContext.of(event.facts()).withOverlay(runtimeOverlay);

        // 2. Standard Rule Evaluation
        StandardRulesOutcome standardOutcome = evaluateStandardRules(
            compiled,
            enrichedFacts,
            evalContext,
            effectiveOptions.traceLevel()
        );

        // 3. Final Rule Evaluation (post-scoring decisioning)
        FinalRulesOutcome finalOutcome = evaluateFinalRules(
            compiled,
            enrichedFacts,
            evalContext,
            standardOutcome,
            effectiveOptions.traceLevel()
        );

        // 4. Fallback resolution
        boolean anyMatched = !standardOutcome.matchedRules().isEmpty() || finalOutcome.matchedFinalRule() != null;
        String resolvedDecision = resolveDecision(finalOutcome.decision(), revision.defaultDecision());
        Map<String, Object> finalOutput = finalOutcome.output().isEmpty()
            ? revision.defaultOutput()
            : finalOutcome.output();

        // 5. History recording
        recordEventIfNeeded(effectiveOptions.recordEvent(), activeEventStore, event, mandatorId);

        long totalDurationMicros = (System.nanoTime() - totalStartNanos) / 1_000L;

        return new EvaluationResult(
            mandatorId,
            revision.id(),
            revision.key(),
            revision.version(),
            revision.status(),
            event.eventId(),
            anyMatched,
            resolvedDecision,
            standardOutcome.score(),
            List.copyOf(finalOutcome.reasonCodes()),
            standardOutcome.matchedRules(),
            standardOutcome.shadowMatchedRules(),
            finalOutcome.matchedFinalRule(),
            finalOutput,
            derivedAttributes,
            standardOutcome.traces(),
            finalOutcome.traces(),
            totalDurationMicros
        );
    }

    private StandardRulesOutcome evaluateStandardRules(
        CompiledRevision compiled,
        FactContext enrichedFacts,
        EvaluationContext evalContext,
        TraceLevel traceLevel
    ) {
        List<Rule> orderedRules = compiled.orderedRules();
        List<MatchedRule> matchedRules = new ArrayList<>();
        List<MatchedRule> shadowMatchedRules = new ArrayList<>();
        List<RuleTrace> traces = traceLevel == TraceLevel.NONE ? List.of() : new ArrayList<>(orderedRules.size());
        Map<String, Object> mergedOutput = new LinkedHashMap<>();
        Set<String> reasonCodes = new LinkedHashSet<>();

        double score = 0.0;
        String currentDecision = null;
        int currentSeverity = Integer.MIN_VALUE;
        boolean stopActiveMatching = false;

        for (Rule rule : orderedRules) {
            boolean inactive = !rule.isEnabled() || !rule.isEffectiveAt(evalContext.evaluationTime());
            boolean skippedByStrategy = !rule.isShadow() && stopActiveMatching;

            if (inactive || skippedByStrategy) {
                if (traceLevel == TraceLevel.FULL) {
                    traces.add(new RuleTrace(rule.id(), rule.name(), rule.priority(), rule.mode(), true, false, null, 0L));
                }
                continue;
            }

            long startNanos = traceLevel == TraceLevel.NONE ? 0L : System.nanoTime();
            ConditionTrace conditionTrace = null;
            boolean ruleMatched;

            if (traceLevel == TraceLevel.FULL) {
                conditionTrace = conditionEvaluator.evaluate(rule.condition(), enrichedFacts, evalContext);
                ruleMatched = conditionTrace != null && conditionTrace.matched();
            } else {
                ruleMatched = conditionEvaluator.matches(rule.condition(), enrichedFacts, evalContext);
                if (ruleMatched && traceLevel == TraceLevel.MATCHED_ONLY) {
                    conditionTrace = conditionEvaluator.evaluate(rule.condition(), enrichedFacts, evalContext);
                }
            }

            if (traceLevel == TraceLevel.FULL || (traceLevel == TraceLevel.MATCHED_ONLY && ruleMatched)) {
                long durationMicros = (System.nanoTime() - startNanos) / 1_000L;
                traces.add(new RuleTrace(rule.id(), rule.name(), rule.priority(), rule.mode(), false, ruleMatched, conditionTrace, durationMicros));
            }

            if (ruleMatched) {
                MatchedRule matchedEntry = new MatchedRule(
                    rule.id(),
                    rule.name(),
                    rule.priority(),
                    rule.score(),
                    rule.scoreMode(),
                    rule.decision(),
                    rule.reasonCodes(),
                    rule.output()
                );

                // SHADOW rules are observed without affecting score, decision, reason codes, or output
                if (rule.isShadow()) {
                    shadowMatchedRules.add(matchedEntry);
                    continue;
                }

                if (rule.score() != null) {
                    score = applyScore(score, rule.score(), rule.scoreMode());
                }

                if (rule.decision() != null && !rule.decision().isBlank()) {
                    int candidateSeverity = compiled.severityOf(rule.decision());
                    if (currentDecision == null || candidateSeverity > currentSeverity) {
                        currentDecision = rule.decision();
                        currentSeverity = candidateSeverity;
                    }
                }

                addNonBlankReasonCodes(reasonCodes, rule.reasonCodes());
                mergeOutputPreservingExisting(mergedOutput, rule.output());
                matchedRules.add(matchedEntry);

                if (compiled.revision().executionStrategy() == ExecutionStrategy.FIRST_MATCH) {
                    stopActiveMatching = true;
                }
            }
        }

        return new StandardRulesOutcome(
            score, currentDecision, matchedRules, shadowMatchedRules, reasonCodes, mergedOutput, traces
        );
    }

    private FinalRulesOutcome evaluateFinalRules(
        CompiledRevision compiled,
        FactContext enrichedFacts,
        EvaluationContext evalContext,
        StandardRulesOutcome standardOutcome,
        TraceLevel traceLevel
    ) {
        List<FinalRule> orderedFinalRules = compiled.orderedFinalRules();
        String decision = standardOutcome.decision();
        Set<String> reasonCodes = standardOutcome.reasonCodes();
        Map<String, Object> mergedOutput = standardOutcome.output();

        if (orderedFinalRules.isEmpty()) {
            return new FinalRulesOutcome(decision, null, reasonCodes, mergedOutput, List.of());
        }

        Map<String, Object> postScoringOverlay = new LinkedHashMap<>(4);
        postScoringOverlay.put("_score", standardOutcome.score());
        postScoringOverlay.put("_matchedRuleCount", standardOutcome.matchedRules().size());
        postScoringOverlay.put("_decision", decision);
        postScoringOverlay.put("_reasonCodes", List.copyOf(reasonCodes));
        FactContext finalRuleFacts = enrichedFacts.withOverlay(postScoringOverlay);

        List<RuleTrace> traces = traceLevel == TraceLevel.NONE ? List.of() : new ArrayList<>(orderedFinalRules.size());
        MatchedRule matchedFinalRule = null;

        for (FinalRule finalRule : orderedFinalRules) {
            RuleMode finalRuleMode = finalRule.enabled() ? RuleMode.ACTIVE : RuleMode.DISABLED;
            if (!finalRule.enabled() || !finalRule.isEffectiveAt(evalContext.evaluationTime()) || matchedFinalRule != null) {
                if (traceLevel == TraceLevel.FULL) {
                    traces.add(new RuleTrace(finalRule.id(), finalRule.name(), finalRule.priority(), finalRuleMode, true, false, null, 0L));
                }
                continue;
            }

            long startNanos = traceLevel == TraceLevel.NONE ? 0L : System.nanoTime();
            ConditionTrace conditionTrace = null;
            boolean matched;

            if (traceLevel == TraceLevel.FULL) {
                conditionTrace = conditionEvaluator.evaluate(finalRule.condition(), finalRuleFacts, evalContext);
                matched = conditionTrace != null && conditionTrace.matched();
            } else {
                matched = conditionEvaluator.matches(finalRule.condition(), finalRuleFacts, evalContext);
                if (matched && traceLevel == TraceLevel.MATCHED_ONLY) {
                    conditionTrace = conditionEvaluator.evaluate(finalRule.condition(), finalRuleFacts, evalContext);
                }
            }

            if (traceLevel == TraceLevel.FULL || (traceLevel == TraceLevel.MATCHED_ONLY && matched)) {
                long durationMicros = (System.nanoTime() - startNanos) / 1_000L;
                traces.add(new RuleTrace(finalRule.id(), finalRule.name(), finalRule.priority(), RuleMode.ACTIVE, false, matched, conditionTrace, durationMicros));
            }

            if (matched) {
                if (finalRule.decision() != null && !finalRule.decision().isBlank()) {
                    decision = finalRule.decision();
                }
                addNonBlankReasonCodes(reasonCodes, finalRule.reasonCodes());
                mergedOutput.putAll(finalRule.output());

                matchedFinalRule = new MatchedRule(
                    finalRule.id(),
                    finalRule.name(),
                    finalRule.priority(),
                    null,
                    null,
                    finalRule.decision(),
                    finalRule.reasonCodes(),
                    finalRule.output()
                );
            }
        }

        return new FinalRulesOutcome(decision, matchedFinalRule, reasonCodes, mergedOutput, traces);
    }

    private String resolveMandatorId(ModelRevision revision, EventRecord event) {
        return (event.mandatorId() != null && !event.mandatorId().isBlank())
            ? event.mandatorId()
            : revision.mandatorId();
    }

    private String resolveDecision(String currentDecision, String defaultDecision) {
        return (currentDecision != null && !currentDecision.isBlank()) ? currentDecision : defaultDecision;
    }

    private void recordEventIfNeeded(
        boolean recordEvent,
        EventStore activeEventStore,
        EventRecord event,
        String mandatorId
    ) {
        if (!recordEvent || activeEventStore == null) {
            return;
        }
        EventRecord toRecord = Objects.equals(event.mandatorId(), mandatorId)
            ? event
            : new EventRecord(event.eventId(), mandatorId, event.timestamp(), event.facts(), event.actualLabel());
        activeEventStore.record(toRecord);
    }

    private void addNonBlankReasonCodes(Set<String> target, List<String> source) {
        for (String code : source) {
            if (code != null && !code.isBlank()) {
                target.add(code);
            }
        }
    }

    private void mergeOutputPreservingExisting(Map<String, Object> target, Map<String, Object> source) {
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            if (!target.containsKey(entry.getKey())) {
                target.put(entry.getKey(), entry.getValue());
            }
        }
    }

    private double applyScore(double current, double ruleScore, ScoreMode mode) {
        return switch (mode == null ? ScoreMode.ADD : mode) {
            case ADD -> current + ruleScore;
            case SET -> ruleScore;
            case MAXIMUM -> Math.max(current, ruleScore);
        };
    }

    public static final class Builder {
        private OperatorRegistry operatorRegistry = OperatorRegistry.withDefaults();
        private ListProvider listProvider = ListProvider.empty();
        private EventStore eventStore = EventStore.inMemory();

        public Builder operatorRegistry(OperatorRegistry operatorRegistry) {
            this.operatorRegistry = operatorRegistry;
            return this;
        }

        public Builder listProvider(ListProvider listProvider) {
            this.listProvider = listProvider;
            return this;
        }

        public Builder eventStore(EventStore eventStore) {
            this.eventStore = eventStore;
            return this;
        }

        public RuleEngine build() {
            return new RuleEngine(operatorRegistry, listProvider, eventStore);
        }
    }
}
