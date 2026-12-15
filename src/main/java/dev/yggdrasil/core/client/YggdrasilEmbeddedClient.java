package dev.yggdrasil.core.client;

import dev.yggdrasil.core.engine.CompiledRevision;
import dev.yggdrasil.core.engine.EvaluationOptions;
import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.RuleEngine;
import dev.yggdrasil.core.masterdata.InMemoryListProvider;
import dev.yggdrasil.core.masterdata.ReferenceList;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.profiling.EventStore;
import dev.yggdrasil.core.profiling.InMemoryEventStore;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Embedded in-process Yggdrasil decision engine that synchronizes the active Champion model and
 * Reference Lists from a Docker/Kubernetes Yggdrasil Control Plane and executes evaluations
 * locally in microseconds with lock-free atomic hot-swaps.
 */
public final class YggdrasilEmbeddedClient implements AutoCloseable {

    private final String mandatorId;
    private final String modelKey;
    private final YggdrasilRemoteClient remoteClient;
    private final boolean ownsRemoteClient;
    private final EventStore eventStore;
    private final EvaluationOptions defaultOptions;
    private final AtomicReference<EmbeddedRuntimeState> state = new AtomicReference<>();
    private final AtomicReference<Instant> lastSyncedAt = new AtomicReference<>();
    private final AtomicReference<Throwable> lastSyncError = new AtomicReference<>();
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final ScheduledExecutorService syncScheduler;

    private YggdrasilEmbeddedClient(
        String mandatorId,
        String modelKey,
        YggdrasilRemoteClient remoteClient,
        boolean ownsRemoteClient,
        EventStore eventStore,
        EvaluationOptions defaultOptions,
        Duration syncInterval,
        RuntimeModelSnapshot initialSnapshot
    ) {
        this.mandatorId = Objects.requireNonNull(mandatorId, "mandatorId must not be null");
        this.modelKey = Objects.requireNonNull(modelKey, "modelKey must not be null");
        this.remoteClient = remoteClient;
        this.ownsRemoteClient = ownsRemoteClient;
        this.eventStore = eventStore == null ? new InMemoryEventStore() : eventStore;
        this.defaultOptions = defaultOptions == null ? EvaluationOptions.defaults() : defaultOptions;

        if (initialSnapshot != null) {
            applySnapshot(initialSnapshot);
        } else if (remoteClient != null) {
            syncNow();
        } else {
            throw new IllegalArgumentException("Either remoteClient or initialSnapshot must be provided");
        }

        if (remoteClient != null && syncInterval != null && !syncInterval.isZero() && !syncInterval.isNegative()) {
            this.syncScheduler = Executors.newSingleThreadScheduledExecutor(runnable ->
                Thread.ofVirtual().name("yggdrasil-sync-" + modelKey).unstarted(runnable)
            );
            long intervalMillis = Math.max(250L, syncInterval.toMillis());
            this.syncScheduler.scheduleWithFixedDelay(
                this::safeBackgroundSync,
                intervalMillis,
                intervalMillis,
                TimeUnit.MILLISECONDS
            );
        } else {
            this.syncScheduler = null;
        }
    }

    /**
     * Connects to the Yggdrasil Control Plane, immediately fetches and compiles the active Champion
     * snapshot, and starts a background Virtual Thread hot-sync loop using {@code config.syncInterval()}.
     */
    public static YggdrasilEmbeddedClient connect(YggdrasilClientConfig config, String modelKey) {
        return connect(config, modelKey, new InMemoryEventStore());
    }

    /**
     * Connects to the Yggdrasil Control Plane using a custom local {@link EventStore} for RAM
     * profiling (Counters &amp; Precedents).
     */
    public static YggdrasilEmbeddedClient connect(
        YggdrasilClientConfig config,
        String modelKey,
        EventStore eventStore
    ) {
        Objects.requireNonNull(config, "config must not be null");
        YggdrasilRemoteClient remote = new YggdrasilRemoteClient(config);
        try {
            return new YggdrasilEmbeddedClient(
                config.mandatorId(),
                modelKey,
                remote,
                true,
                eventStore,
                new EvaluationOptions(config.recordEvents(), config.defaultTraceLevel()),
                config.syncInterval(),
                null
            );
        } catch (RuntimeException e) {
            remote.close();
            throw e;
        }
    }

    /**
     * Creates an embedded client backed by an existing {@link YggdrasilRemoteClient}.
     */
    public static YggdrasilEmbeddedClient connect(
        YggdrasilRemoteClient remoteClient,
        String modelKey,
        EventStore eventStore,
        Duration syncInterval
    ) {
        Objects.requireNonNull(remoteClient, "remoteClient must not be null");
        YggdrasilClientConfig cfg = remoteClient.config();
        return new YggdrasilEmbeddedClient(
            cfg.mandatorId(),
            modelKey,
            remoteClient,
            false,
            eventStore,
            new EvaluationOptions(cfg.recordEvents(), cfg.defaultTraceLevel()),
            syncInterval,
            null
        );
    }

    /**
     * Creates a fully offline embedded client directly from a {@link RuntimeModelSnapshot}
     * (useful for air-gapped services, JSON bundle loading, or unit tests).
     */
    public static YggdrasilEmbeddedClient fromSnapshot(RuntimeModelSnapshot snapshot) {
        return fromSnapshot(snapshot, new InMemoryEventStore());
    }

    public static YggdrasilEmbeddedClient fromSnapshot(RuntimeModelSnapshot snapshot, EventStore eventStore) {
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        return new YggdrasilEmbeddedClient(
            snapshot.mandatorId(),
            snapshot.modelKey(),
            null,
            false,
            eventStore,
            EvaluationOptions.defaults(),
            Duration.ZERO,
            snapshot
        );
    }

    /**
     * Pulls the latest Champion revision and Reference Lists from the Control Plane and atomically
     * swaps the compiled engine state.
     */
    public RuntimeModelSnapshot syncNow() {
        if (remoteClient == null) {
            return currentSnapshot();
        }
        RuntimeModelSnapshot fetched = remoteClient.fetchSnapshot(modelKey);
        applySnapshot(fetched);
        lastSyncError.set(null);
        return fetched;
    }

    /**
     * Applies a locally supplied {@link RuntimeModelSnapshot} atomically (zero downtime).
     */
    public void applySnapshot(RuntimeModelSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        InMemoryListProvider listProvider = new InMemoryListProvider();
        for (ReferenceList list : snapshot.referenceLists()) {
            listProvider.register(list);
        }
        RuleEngine engine = RuleEngine.builder()
            .eventStore(eventStore)
            .listProvider(listProvider)
            .build();
        CompiledRevision compiled = engine.compile(snapshot.champion());
        state.set(new EmbeddedRuntimeState(snapshot, compiled, engine));
        lastSyncedAt.set(Instant.now());
    }

    /**
     * Evaluates a single map of facts locally in-process in microseconds.
     */
    public EvaluationResult evaluate(Map<String, Object> facts) {
        EventRecord event = new EventRecord(
            UUID.randomUUID().toString(),
            mandatorId,
            Instant.now(),
            facts == null ? Map.of() : facts,
            null
        );
        return evaluate(event, defaultOptions);
    }

    /**
     * Evaluates an explicit {@link EventRecord} locally in-process using the current compiled Champion.
     */
    public EvaluationResult evaluate(EventRecord event, EvaluationOptions options) {
        Objects.requireNonNull(event, "event must not be null");
        EmbeddedRuntimeState current = requireState();
        EventRecord scoped = (event.mandatorId() == null || event.mandatorId().isBlank())
            ? new EventRecord(event.eventId(), mandatorId, event.timestamp(), event.facts(), event.actualLabel())
            : event;
        EvaluationOptions effective = options == null ? defaultOptions : options;
        return current.ruleEngine().evaluate(current.compiledRevision(), scoped, effective);
    }

    /**
     * Evaluates a batch of events locally in-process (sequentially or concurrently via Virtual Threads).
     */
    public List<EvaluationResult> evaluateBatch(
        List<EventRecord> events,
        EvaluationOptions options,
        boolean concurrent,
        int maxConcurrency
    ) {
        Objects.requireNonNull(events, "events must not be null");
        EmbeddedRuntimeState current = requireState();
        EvaluationOptions effective = options == null ? defaultOptions : options;
        if (concurrent) {
            return current.ruleEngine().evaluateBatchConcurrent(
                current.compiledRevision(),
                events,
                effective,
                maxConcurrency <= 0 ? 16 : maxConcurrency
            );
        }
        return current.ruleEngine().evaluateBatch(current.compiledRevision(), events, effective);
    }

    public RuntimeModelSnapshot currentSnapshot() {
        return requireState().snapshot();
    }

    public ModelRevision currentChampion() {
        return requireState().snapshot().champion();
    }

    public int loadedVersion() {
        return requireState().snapshot().champion().version();
    }

    public EventStore eventStore() {
        return eventStore;
    }

    public Optional<Instant> lastSyncedAt() {
        return Optional.ofNullable(lastSyncedAt.get());
    }

    public Optional<Throwable> lastSyncError() {
        return Optional.ofNullable(lastSyncError.get());
    }

    public boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            if (syncScheduler != null) {
                syncScheduler.shutdownNow();
            }
            if (ownsRemoteClient && remoteClient != null) {
                remoteClient.close();
            }
        }
    }

    private void safeBackgroundSync() {
        if (closed.get()) {
            return;
        }
        try {
            syncNow();
        } catch (Throwable error) {
            // Preserve the last compiled Champion in memory so runtime traffic is never disrupted
            lastSyncError.set(error);
        }
    }

    private EmbeddedRuntimeState requireState() {
        EmbeddedRuntimeState current = state.get();
        if (current == null) {
            throw new IllegalStateException("No compiled Champion loaded for model '" + modelKey + "'");
        }
        return current;
    }
}
