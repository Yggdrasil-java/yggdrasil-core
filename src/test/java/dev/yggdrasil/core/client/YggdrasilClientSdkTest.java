package dev.yggdrasil.core.client;

import com.sun.net.httpserver.HttpServer;
import dev.yggdrasil.core.engine.EvaluationOptions;
import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.RuleEngine;
import dev.yggdrasil.core.engine.TraceLevel;
import dev.yggdrasil.core.masterdata.ReferenceList;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.RevisionStatus;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.serialization.ModelSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class YggdrasilClientSdkTest {

    private static final String MANDATOR_ID = "banco-pix-demo";
    private static final String MODEL_KEY = "pix.fraud";
    private static final String API_KEY = "ygg_live_secret_test_key";

    private final ModelSerializer serializer = new ModelSerializer();
    private final AtomicReference<RuntimeModelSnapshot> currentSnapshot = new AtomicReference<>();
    private HttpServer server;
    private String baseUrl;

    @BeforeEach
    void setUp() throws IOException {
        currentSnapshot.set(buildSnapshot(1, 5000.0, Set.of("fraude@evil.com")));

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/actuator/health", exchange -> {
            writeJson(exchange, 200, "{\"status\":\"UP\"}");
        });
        server.createContext("/api/v1/mandators/" + MANDATOR_ID + "/evaluate/" + MODEL_KEY + "/snapshot", exchange -> {
            if (!API_KEY.equals(exchange.getRequestHeaders().getFirst("X-API-Key"))) {
                writeJson(exchange, 401, "{\"title\":\"Unauthorized\"}");
                return;
            }
            writeJson(exchange, 200, serializer.toJson(currentSnapshot.get()));
        });
        server.createContext("/api/v1/mandators/" + MANDATOR_ID + "/evaluate/" + MODEL_KEY + "/batch", exchange -> {
            if (!API_KEY.equals(exchange.getRequestHeaders().getFirst("X-API-Key"))) {
                writeJson(exchange, 401, "{\"title\":\"Unauthorized\"}");
                return;
            }
            RuntimeModelSnapshot snap = currentSnapshot.get();
            RuleEngine engine = new RuleEngine();
            var compiled = engine.compile(snap.champion());
            EvaluationResult r1 = engine.evaluate(compiled, EventRecord.of("e1", MANDATOR_ID, Instant.now(), Map.of("amount", 100.0)), EvaluationOptions.defaults());
            EvaluationResult r2 = engine.evaluate(compiled, EventRecord.of("e2", MANDATOR_ID, Instant.now(), Map.of("amount", 8500.0)), EvaluationOptions.defaults());
            writeJson(exchange, 200, serializer.toJson(List.of(r1, r2)));
        });
        server.createContext("/api/v1/mandators/" + MANDATOR_ID + "/evaluate/" + MODEL_KEY, exchange -> {
            if (!API_KEY.equals(exchange.getRequestHeaders().getFirst("X-API-Key"))) {
                writeJson(exchange, 401, "{\"title\":\"Unauthorized\"}");
                return;
            }
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<String, Object> parsed = serializer.mapFromJson(body);
            @SuppressWarnings("unchecked")
            Map<String, Object> facts = (Map<String, Object>) parsed.getOrDefault("facts", Map.of());
            RuntimeModelSnapshot snap = currentSnapshot.get();
            RuleEngine engine = new RuleEngine();
            EvaluationResult result = engine.evaluate(
                engine.compile(snap.champion()),
                EventRecord.of("remote-1", MANDATOR_ID, Instant.now(), facts),
                new EvaluationOptions(false, TraceLevel.FULL)
            );
            writeJson(exchange, 200, serializer.toJson(result));
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void remoteClientShouldEvaluateSingleBatchAndCheckHealth() {
        YggdrasilClientConfig config = YggdrasilClientConfig.builder(baseUrl, MANDATOR_ID)
            .apiKey(API_KEY)
            .defaultTraceLevel(TraceLevel.FULL)
            .build();

        try (YggdrasilRemoteClient client = new YggdrasilRemoteClient(config)) {
            assertTrue(client.isHealthy());

            EvaluationResult high = client.evaluate(MODEL_KEY, Map.of("amount", 7500.0, "payee", "ok@bank.com"));
            assertEquals("DECLINE", high.decision());
            assertEquals(90.0, high.score());

            List<EvaluationResult> batch = client.evaluateBatch(
                MODEL_KEY,
                List.of(
                    EventRecord.of("e1", MANDATOR_ID, Instant.now(), Map.of("amount", 100.0)),
                    EventRecord.of("e2", MANDATOR_ID, Instant.now(), Map.of("amount", 8500.0))
                ),
                EvaluationOptions.defaults(),
                false,
                4
            );
            assertEquals(2, batch.size());
            assertEquals("APPROVE", batch.get(0).decision());
            assertEquals("DECLINE", batch.get(1).decision());
        }
    }

    @Test
    void remoteClientShouldPropagateHttpUnauthorizedAsClientException() {
        YggdrasilClientConfig badConfig = YggdrasilClientConfig.builder(baseUrl, MANDATOR_ID)
            .apiKey("wrong-key")
            .build();

        try (YggdrasilRemoteClient client = new YggdrasilRemoteClient(badConfig)) {
            YggdrasilClientException ex = assertThrows(
                YggdrasilClientException.class,
                () -> client.fetchSnapshot(MODEL_KEY)
            );
            assertEquals(401, ex.statusCode());
        }
    }

    @Test
    void embeddedClientShouldEvaluateLocallyWithReferenceListsHotSwapAndSurviveOutage() {
        YggdrasilClientConfig config = YggdrasilClientConfig.builder(baseUrl, MANDATOR_ID)
            .apiKey(API_KEY)
            .syncInterval(Duration.ZERO)
            .build();

        try (YggdrasilEmbeddedClient embedded = YggdrasilEmbeddedClient.connect(config, MODEL_KEY)) {
            assertEquals(1, embedded.loadedVersion());

            // 1. Evaluate using Reference List synced from Control Plane
            EvaluationResult denylistHit = embedded.evaluate(Map.of("amount", 50.0, "payee", "fraude@evil.com"));
            assertEquals("DECLINE", denylistHit.decision());
            assertTrue(denylistHit.reasonCodes().contains("DENYLIST_PAYEE"));

            // 2. Amount 4000 is below v1 threshold (5000) -> APPROVE
            EvaluationResult belowThreshold = embedded.evaluate(Map.of("amount", 4000.0, "payee", "normal@bank.com"));
            assertEquals("APPROVE", belowThreshold.decision());

            // 3. Control Plane promotes v2 lowering threshold to 3000 -> hot-swap!
            currentSnapshot.set(buildSnapshot(2, 3000.0, Set.of("fraude@evil.com", "laranja@bank.com")));
            embedded.syncNow();
            assertEquals(2, embedded.loadedVersion());

            EvaluationResult nowDeclined = embedded.evaluate(Map.of("amount", 4000.0, "payee", "normal@bank.com"));
            assertEquals("DECLINE", nowDeclined.decision());

            // 4. Control Plane goes offline -> embedded engine keeps serving locally with zero disruption
            server.stop(0);
            server = null;
            EvaluationResult offlineResult = embedded.evaluate(Map.of("amount", 150.0, "payee", "laranja@bank.com"));
            assertEquals("DECLINE", offlineResult.decision());
            assertFalse(embedded.isClosed());
        }
    }

    private RuntimeModelSnapshot buildSnapshot(int version, double amountThreshold, Set<String> blockedPayees) {
        ModelRevision revision = ModelRevision.builder(MANDATOR_ID, MODEL_KEY, "PIX Fraud Model")
            .id(MODEL_KEY + "-v" + version)
            .version(version)
            .status(RevisionStatus.CHAMPION)
            .decisions(List.of(
                new DecisionDefinition("APPROVE", "Aprovar", 10, "#10b981"),
                new DecisionDefinition("DECLINE", "Bloquear", 100, "#ef4444")
            ))
            .defaultDecision("APPROVE")
            .rules(List.of(
                Rule.builder("R-DENYLIST", "Payee in Denylist")
                    .priority(200)
                    .condition(ConditionLeaf.inList("payee", "pix_denylist"))
                    .decision("DECLINE")
                    .score(100.0)
                    .reasonCodes("DENYLIST_PAYEE")
                    .build(),
                Rule.builder("R-HIGH-AMOUNT", "High Amount")
                    .priority(100)
                    .condition(ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN_OR_EQUALS, amountThreshold))
                    .decision("DECLINE")
                    .score(90.0)
                    .reasonCodes("HIGH_AMOUNT")
                    .build()
            ))
            .build();

        ReferenceList list = new ReferenceList(
            "pix_denylist",
            "Blocked PIX payees",
            MANDATOR_ID,
            true,
            blockedPayees
        );

        return new RuntimeModelSnapshot(MANDATOR_ID, MODEL_KEY, revision, List.of(list), Instant.now());
    }

    private void writeJson(com.sun.net.httpserver.HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
