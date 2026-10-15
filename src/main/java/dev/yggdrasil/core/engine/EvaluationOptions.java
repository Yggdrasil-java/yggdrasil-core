package dev.yggdrasil.core.engine;

/**
 * Runtime evaluation options controlling history persistence and trace verbosity.
 */
public record EvaluationOptions(
    boolean recordEvent,
    TraceLevel traceLevel
) {

    public EvaluationOptions {
        traceLevel = traceLevel == null ? TraceLevel.FULL : traceLevel;
    }

    public static EvaluationOptions defaults() {
        return new EvaluationOptions(true, TraceLevel.FULL);
    }

    public static EvaluationOptions sandbox() {
        return new EvaluationOptions(false, TraceLevel.FULL);
    }

    public static EvaluationOptions productionMatchedOnly() {
        return new EvaluationOptions(true, TraceLevel.MATCHED_ONLY);
    }

    public static EvaluationOptions highThroughput() {
        return new EvaluationOptions(true, TraceLevel.NONE);
    }
}
