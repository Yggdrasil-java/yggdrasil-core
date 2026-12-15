package dev.yggdrasil.core.serialization;

import dev.yggdrasil.core.client.RuntimeModelSnapshot;
import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.profiling.EventPage;
import dev.yggdrasil.core.profiling.EventQuery;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.resolver.FactContext;
import dev.yggdrasil.core.simulation.SimulationReport;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Jackson 3 JSON serializer/deserializer for {@link ModelRevision}, {@link EventRecord},
 * {@link EvaluationResult}, {@link SimulationReport}, {@link EventQuery}, and {@link EventPage}.
 * Shared contract between the core engine, Spring Boot 4 backend (SQLite), and Angular UI.
 */
public final class ModelSerializer {

    private static final TypeReference<LinkedHashMap<String, Object>> MAP_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<EvaluationResult>> EVALUATION_RESULT_LIST_TYPE = new TypeReference<>() {};

    private final JsonMapper jsonMapper;

    public ModelSerializer() {
        this(defaultJsonMapper());
    }

    public ModelSerializer(JsonMapper jsonMapper) {
        this.jsonMapper = Objects.requireNonNull(jsonMapper, "jsonMapper must not be null");
    }

    public static JsonMapper defaultJsonMapper() {
        return JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    }

    public JsonMapper jsonMapper() {
        return jsonMapper;
    }

    public String toJson(ModelRevision revision) {
        return write(revision, false, "ModelRevision");
    }

    public String toPrettyJson(ModelRevision revision) {
        return write(revision, true, "ModelRevision");
    }

    public ModelRevision revisionFromJson(String json) {
        try {
            return jsonMapper.readValue(json, ModelRevision.class);
        } catch (JacksonException e) {
            throw new RuleSerializationException("Failed to deserialize ModelRevision from JSON", e);
        }
    }

    public EventRecord eventFromJson(String json) {
        try {
            return jsonMapper.readValue(json, EventRecord.class);
        } catch (JacksonException e) {
            throw new RuleSerializationException("Failed to deserialize EventRecord from JSON", e);
        }
    }

    public FactContext factsFromJson(String json) {
        try {
            Map<String, Object> facts = jsonMapper.readValue(json, MAP_TYPE);
            return FactContext.of(facts);
        } catch (JacksonException e) {
            throw new RuleSerializationException("Failed to deserialize facts JSON", e);
        }
    }

    public Map<String, Object> mapFromJson(String json) {
        try {
            Map<String, Object> map = jsonMapper.readValue(json, MAP_TYPE);
            return map == null ? Map.of() : map;
        } catch (JacksonException e) {
            throw new RuleSerializationException("Failed to deserialize JSON object to Map", e);
        }
    }

    public String toJson(Object value) {
        return write(value, false, value == null ? "null" : value.getClass().getSimpleName());
    }

    public String toJson(EvaluationResult result) {
        return write(result, false, "EvaluationResult");
    }

    public EvaluationResult evaluationResultFromJson(String json) {
        try {
            return jsonMapper.readValue(json, EvaluationResult.class);
        } catch (JacksonException e) {
            throw new RuleSerializationException("Failed to deserialize EvaluationResult from JSON", e);
        }
    }

    public List<EvaluationResult> evaluationResultListFromJson(String json) {
        try {
            List<EvaluationResult> list = jsonMapper.readValue(json, EVALUATION_RESULT_LIST_TYPE);
            return list == null ? List.of() : list;
        } catch (JacksonException e) {
            throw new RuleSerializationException("Failed to deserialize EvaluationResult list from JSON", e);
        }
    }

    public RuntimeModelSnapshot runtimeSnapshotFromJson(String json) {
        try {
            return jsonMapper.readValue(json, RuntimeModelSnapshot.class);
        } catch (JacksonException e) {
            throw new RuleSerializationException("Failed to deserialize RuntimeModelSnapshot from JSON", e);
        }
    }

    public String toPrettyJson(EvaluationResult result) {
        return write(result, true, "EvaluationResult");
    }

    public String toJson(SimulationReport report) {
        return write(report, false, "SimulationReport");
    }

    public String toPrettyJson(SimulationReport report) {
        return write(report, true, "SimulationReport");
    }

    public String toJson(EventQuery query) {
        return write(query, false, "EventQuery");
    }

    public EventQuery queryFromJson(String json) {
        try {
            return jsonMapper.readValue(json, EventQuery.class);
        } catch (JacksonException e) {
            throw new RuleSerializationException("Failed to deserialize EventQuery from JSON", e);
        }
    }

    public String toJson(EventPage page) {
        return write(page, false, "EventPage");
    }

    private String write(Object value, boolean pretty, String label) {
        try {
            return pretty
                ? jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsString(value)
                : jsonMapper.writeValueAsString(value);
        } catch (JacksonException e) {
            throw new RuleSerializationException("Failed to serialize " + label + " to JSON", e);
        }
    }
}
