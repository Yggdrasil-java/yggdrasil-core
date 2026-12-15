package dev.yggdrasil.core.client;

import dev.yggdrasil.core.concurrency.VirtualExecutors;
import dev.yggdrasil.core.engine.EvaluationOptions;
import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.TraceLevel;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.serialization.ModelSerializer;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

/**
 * Zero-dependency Java 25 HTTP client for invoking a Yggdrasil Control Plane (Docker / Kubernetes)
 * over REST using mandator-scoped API Keys or Bearer JWT tokens.
 */
public final class YggdrasilRemoteClient implements AutoCloseable {

    private final YggdrasilClientConfig config;
    private final ModelSerializer serializer;
    private final ExecutorService httpExecutor;
    private final HttpClient httpClient;
    private final boolean ownsHttpClient;

    public YggdrasilRemoteClient(YggdrasilClientConfig config) {
        this(config, new ModelSerializer(), null);
    }

    public YggdrasilRemoteClient(YggdrasilClientConfig config, ModelSerializer serializer) {
        this(config, serializer, null);
    }

    public YggdrasilRemoteClient(
        YggdrasilClientConfig config,
        ModelSerializer serializer,
        HttpClient customHttpClient
    ) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.serializer = Objects.requireNonNull(serializer, "serializer must not be null");
        if (customHttpClient != null) {
            this.httpExecutor = null;
            this.httpClient = customHttpClient;
            this.ownsHttpClient = false;
        } else {
            this.httpExecutor = VirtualExecutors.newExecutor();
            this.httpClient = HttpClient.newBuilder()
                .connectTimeout(config.connectTimeout())
                .executor(this.httpExecutor)
                .build();
            this.ownsHttpClient = true;
        }
    }

    public YggdrasilClientConfig config() {
        return config;
    }

    /**
     * Evaluates a single transaction/event against the active Champion of {@code modelKey}
     * on the remote Yggdrasil Control Plane.
     */
    public EvaluationResult evaluate(String modelKey, Map<String, Object> facts) {
        EventRecord event = new EventRecord(
            UUID.randomUUID().toString(),
            config.mandatorId(),
            Instant.now(),
            facts == null ? Map.of() : facts,
            null
        );
        return evaluate(modelKey, event, new EvaluationOptions(config.recordEvents(), config.defaultTraceLevel()));
    }

    /**
     * Evaluates an explicit {@link EventRecord} with custom {@link EvaluationOptions}.
     */
    public EvaluationResult evaluate(String modelKey, EventRecord event, EvaluationOptions options) {
        requireModelKey(modelKey);
        Objects.requireNonNull(event, "event must not be null");
        EvaluationOptions effective = options == null
            ? new EvaluationOptions(config.recordEvents(), config.defaultTraceLevel())
            : options;

        String url = config.normalizedBaseUrl()
            + "/api/v1/mandators/" + encodeSegment(config.mandatorId())
            + "/evaluate/" + encodeSegment(modelKey)
            + "?recordEvent=" + effective.recordEvent()
            + "&traceLevel=" + effective.traceLevel().name();

        String body = serializer.toJson(toEventPayload(event));
        String responseJson = sendPost(url, body);
        return serializer.evaluationResultFromJson(responseJson);
    }

    /**
     * Evaluates a batch of events in one HTTP call against the remote Yggdrasil Control Plane.
     */
    public List<EvaluationResult> evaluateBatch(
        String modelKey,
        List<EventRecord> events,
        EvaluationOptions options,
        boolean concurrent,
        int maxConcurrency
    ) {
        requireModelKey(modelKey);
        Objects.requireNonNull(events, "events must not be null");
        EvaluationOptions effective = options == null
            ? new EvaluationOptions(!concurrent, TraceLevel.NONE)
            : options;

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("events", events.stream().map(this::toEventPayload).toList());
        payload.put("recordEvent", effective.recordEvent());
        payload.put("traceLevel", effective.traceLevel().name());
        payload.put("concurrent", concurrent);
        payload.put("maxConcurrency", maxConcurrency <= 0 ? 16 : maxConcurrency);

        String url = config.normalizedBaseUrl()
            + "/api/v1/mandators/" + encodeSegment(config.mandatorId())
            + "/evaluate/" + encodeSegment(modelKey)
            + "/batch";

        String responseJson = sendPost(url, serializer.toJson(payload));
        return serializer.evaluationResultListFromJson(responseJson);
    }

    /**
     * Fetches the atomic runtime bundle (active Champion {@code ModelRevision} + all applicable
     * {@code ReferenceList}s) so an embedded client can execute decisions locally in microseconds.
     */
    public RuntimeModelSnapshot fetchSnapshot(String modelKey) {
        requireModelKey(modelKey);
        String url = config.normalizedBaseUrl()
            + "/api/v1/mandators/" + encodeSegment(config.mandatorId())
            + "/evaluate/" + encodeSegment(modelKey)
            + "/snapshot";

        String responseJson = sendGet(url);
        return serializer.runtimeSnapshotFromJson(responseJson);
    }

    /**
     * Checks whether the remote Yggdrasil Control Plane reports healthy on {@code /actuator/health}.
     */
    public boolean isHealthy() {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(config.normalizedBaseUrl() + "/actuator/health"))
                .timeout(config.requestTimeout())
                .GET()
                .build();
            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            return response.statusCode() >= 200 && response.statusCode() < 300;
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return false;
        }
    }

    @Override
    public void close() {
        if (ownsHttpClient && httpExecutor != null) {
            httpExecutor.close();
        }
    }

    private String sendGet(String url) {
        HttpRequest request = applyAuth(HttpRequest.newBuilder(URI.create(url)))
            .timeout(config.requestTimeout())
            .header("Accept", "application/json")
            .GET()
            .build();
        return execute(request);
    }

    private String sendPost(String url, String jsonBody) {
        HttpRequest request = applyAuth(HttpRequest.newBuilder(URI.create(url)))
            .timeout(config.requestTimeout())
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
            .build();
        return execute(request);
    }

    private HttpRequest.Builder applyAuth(HttpRequest.Builder builder) {
        if (config.apiKey() != null && !config.apiKey().isBlank()) {
            builder.header(config.apiKeyHeader(), config.apiKey());
        } else if (config.bearerToken() != null && !config.bearerToken().isBlank()) {
            builder.header("Authorization", "Bearer " + config.bearerToken());
        }
        return builder;
    }

    private String execute(HttpRequest request) {
        try {
            HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                throw new YggdrasilClientException(
                    "Yggdrasil Control Plane returned HTTP " + status + " for " + request.method() + " " + request.uri(),
                    status,
                    response.body()
                );
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new YggdrasilClientException("Interrupted while calling Yggdrasil Control Plane: " + request.uri(), e);
        } catch (IOException e) {
            throw new YggdrasilClientException("I/O error calling Yggdrasil Control Plane: " + request.uri(), e);
        }
    }

    private Map<String, Object> toEventPayload(EventRecord event) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("eventId", event.eventId());
        map.put("timestamp", event.timestamp());
        map.put("facts", event.facts());
        if (event.actualLabel() != null) {
            map.put("actualLabel", event.actualLabel());
        }
        return map;
    }

    private static void requireModelKey(String modelKey) {
        if (modelKey == null || modelKey.isBlank()) {
            throw new IllegalArgumentException("modelKey must not be blank");
        }
    }

    private static String encodeSegment(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
