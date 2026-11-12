package dev.yggdrasil.core.simulation;

import dev.yggdrasil.core.concurrency.VirtualExecutors;
import dev.yggdrasil.core.engine.CompiledRevision;
import dev.yggdrasil.core.engine.EvaluationOptions;
import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.MatchedRule;
import dev.yggdrasil.core.engine.RuleEngine;
import dev.yggdrasil.core.masterdata.ListProvider;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.profiling.EventStore;
import dev.yggdrasil.core.profiling.InMemoryEventStore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;

/**
 * Back-testing engine that replays a historical stream of {@link EventRecord}s against
 * a Champion and one or more Challenger revisions concurrently on Java 25 Virtual Threads
 * using isolated temporary {@link EventStore}s (zero impact on live production state).
 */
public final class SimulationEngine {

    private static final String UNDECIDED = "<NONE>";
    private static final int DEFAULT_MAX_PARALLEL_REPLAYS = 8;

    private final RuleEngine ruleEngine;

    public SimulationEngine(RuleEngine ruleEngine) {
        this.ruleEngine = Objects.requireNonNull(ruleEngine, "ruleEngine must not be null");
    }

    public SimulationReport simulate(
        ModelRevision champion,
        ModelRevision challenger,
        List<EventRecord> historicalEvents
    ) {
        return simulate(champion, challenger, historicalEvents, SimulationConfig.defaults(), ruleEngine.listProvider());
    }

    public SimulationReport simulate(
        ModelRevision champion,
        ModelRevision challenger,
        List<EventRecord> historicalEvents,
        SimulationConfig config
    ) {
        return simulate(champion, challenger, historicalEvents, config, ruleEngine.listProvider());
    }

    public SimulationReport simulate(
        ModelRevision champion,
        ModelRevision challenger,
        List<EventRecord> historicalEvents,
        SimulationConfig config,
        ListProvider listProvider
    ) {
        Objects.requireNonNull(challenger, "challenger must not be null");
        return simulateChallengers(champion, List.of(challenger), historicalEvents, config, listProvider).get(0);
    }

    /**
     * Evaluates the Champion once and replays all {@code challengers} concurrently on bounded
     * Java 25 Virtual Threads, avoiding repeated Champion replays when comparing multiple candidates.
     */
    public List<SimulationReport> simulateChallengers(
        ModelRevision champion,
        List<ModelRevision> challengers,
        List<EventRecord> historicalEvents,
        SimulationConfig config,
        ListProvider listProvider
    ) {
        Objects.requireNonNull(champion, "champion must not be null");
        Objects.requireNonNull(challengers, "challengers must not be null");
        if (challengers.isEmpty()) {
            return List.of();
        }

        SimulationConfig effectiveConfig = config == null ? SimulationConfig.defaults() : config;
        ListProvider effectiveLists = listProvider == null ? ListProvider.empty() : listProvider;

        long startNanos = System.nanoTime();

        List<EventRecord> chronologicalEvents = historicalEvents == null
            ? List.of()
            : historicalEvents.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(EventRecord::timestamp))
                .toList();

        // Build isolated replay tasks: task[0] = Champion, task[1..N] = Challengers
        List<Callable<SimulationReplayOutcome>> replayTasks = new ArrayList<>(challengers.size() + 1);
        replayTasks.add(() -> replaySingleModel(champion, chronologicalEvents, effectiveConfig, effectiveLists));
        for (ModelRevision challenger : challengers) {
            Objects.requireNonNull(challenger, "challenger in list must not be null");
            replayTasks.add(() -> replaySingleModel(challenger, chronologicalEvents, effectiveConfig, effectiveLists));
        }

        // Execute all isolated replays concurrently on named Virtual Threads
        List<SimulationReplayOutcome> outcomes = VirtualExecutors.runAll(replayTasks, DEFAULT_MAX_PARALLEL_REPLAYS);
        SimulationReplayOutcome championOutcome = outcomes.get(0);

        long durationMicros = (System.nanoTime() - startNanos) / 1_000L;

        List<SimulationReport> reports = new ArrayList<>(challengers.size());
        for (int i = 1; i < outcomes.size(); i++) {
            reports.add(buildComparisonReport(
                champion.mandatorId(),
                chronologicalEvents,
                championOutcome,
                outcomes.get(i),
                effectiveConfig,
                durationMicros
            ));
        }
        return List.copyOf(reports);
    }

    private SimulationReplayOutcome replaySingleModel(
        ModelRevision revision,
        List<EventRecord> chronologicalEvents,
        SimulationConfig config,
        ListProvider listProvider
    ) {
        CompiledRevision compiled = CompiledRevision.compile(revision);
        EventStore isolatedStore = InMemoryEventStore.unbounded();
        compiled.indexFieldSets().forEach(idx -> isolatedStore.registerIndex(revision.mandatorId(), idx));

        EvaluationOptions simOptions = EvaluationOptions.highThroughput();
        SimulationMetricsAccumulator accumulator = new SimulationMetricsAccumulator(revision, config);
        List<EvaluationResult> results = new ArrayList<>(chronologicalEvents.size());

        for (EventRecord event : chronologicalEvents) {
            EvaluationResult result = ruleEngine.evaluateWith(compiled, event, isolatedStore, listProvider, simOptions);
            accumulator.record(event, result);
            results.add(result);
        }

        return new SimulationReplayOutcome(accumulator.build(chronologicalEvents.size()), results);
    }

    private SimulationReport buildComparisonReport(
        String mandatorId,
        List<EventRecord> chronologicalEvents,
        SimulationReplayOutcome championOutcome,
        SimulationReplayOutcome challengerOutcome,
        SimulationConfig config,
        long durationMicros
    ) {
        Map<String, Map<String, Long>> transitions = new LinkedHashMap<>();
        long changedCount = 0;
        List<SimulationEventDiff> changedSamples = new ArrayList<>();

        for (int i = 0; i < chronologicalEvents.size(); i++) {
            EventRecord event = chronologicalEvents.get(i);
            EvaluationResult champRes = championOutcome.results().get(i);
            EvaluationResult challRes = challengerOutcome.results().get(i);

            String fromDec = normalizeDecision(champRes.decision());
            String toDec = normalizeDecision(challRes.decision());

            transitions
                .computeIfAbsent(fromDec, k -> new LinkedHashMap<>())
                .merge(toDec, 1L, Long::sum);

            if (!Objects.equals(champRes.decision(), challRes.decision())) {
                changedCount++;
                if (changedSamples.size() < config.maxChangedSamples()) {
                    changedSamples.add(new SimulationEventDiff(
                        event.eventId(),
                        event.timestamp(),
                        event.actualLabel(),
                        champRes.decision(),
                        challRes.decision(),
                        champRes.score(),
                        challRes.score(),
                        champRes.matchedRules().stream().map(MatchedRule::ruleId).toList(),
                        challRes.matchedRules().stream().map(MatchedRule::ruleId).toList()
                    ));
                }
            }
        }

        return new SimulationReport(
            mandatorId,
            chronologicalEvents.size(),
            durationMicros,
            championOutcome.metrics(),
            challengerOutcome.metrics(),
            transitions,
            changedCount,
            changedSamples
        );
    }

    static String normalizeDecision(String decision) {
        return (decision == null || decision.isBlank()) ? UNDECIDED : decision;
    }
}
