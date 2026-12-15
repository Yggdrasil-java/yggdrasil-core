package dev.yggdrasil.core.client;

import dev.yggdrasil.core.engine.TraceLevel;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;

/**
 * Configuration for connecting {@link YggdrasilRemoteClient} or {@link YggdrasilEmbeddedClient}
 * to a Yggdrasil Control Plane instance (e.g., running via Docker Compose or Kubernetes).
 */
public record YggdrasilClientConfig(
    URI baseUri,
    String mandatorId,
    String apiKey,
    String bearerToken,
    String apiKeyHeader,
    Duration connectTimeout,
    Duration requestTimeout,
    Duration syncInterval,
    TraceLevel defaultTraceLevel,
    boolean recordEvents
) {
    public static final String DEFAULT_API_KEY_HEADER = "X-API-Key";
    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(3);
    public static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(5);
    public static final Duration DEFAULT_SYNC_INTERVAL = Duration.ofSeconds(15);

    public YggdrasilClientConfig {
        Objects.requireNonNull(baseUri, "baseUri must not be null");
        if (mandatorId == null || mandatorId.isBlank()) {
            throw new IllegalArgumentException("mandatorId must not be blank");
        }
        apiKeyHeader = (apiKeyHeader == null || apiKeyHeader.isBlank()) ? DEFAULT_API_KEY_HEADER : apiKeyHeader;
        connectTimeout = connectTimeout == null ? DEFAULT_CONNECT_TIMEOUT : connectTimeout;
        requestTimeout = requestTimeout == null ? DEFAULT_REQUEST_TIMEOUT : requestTimeout;
        syncInterval = syncInterval == null ? DEFAULT_SYNC_INTERVAL : syncInterval;
        defaultTraceLevel = defaultTraceLevel == null ? TraceLevel.MATCHED_ONLY : defaultTraceLevel;
    }

    public String normalizedBaseUrl() {
        String raw = baseUri.toString();
        return raw.endsWith("/") ? raw.substring(0, raw.length() - 1) : raw;
    }

    public static Builder builder(String baseUrl, String mandatorId) {
        return new Builder(URI.create(Objects.requireNonNull(baseUrl, "baseUrl must not be null")), mandatorId);
    }

    public static Builder builder(URI baseUri, String mandatorId) {
        return new Builder(baseUri, mandatorId);
    }

    public static final class Builder {
        private final URI baseUri;
        private final String mandatorId;
        private String apiKey;
        private String bearerToken;
        private String apiKeyHeader = DEFAULT_API_KEY_HEADER;
        private Duration connectTimeout = DEFAULT_CONNECT_TIMEOUT;
        private Duration requestTimeout = DEFAULT_REQUEST_TIMEOUT;
        private Duration syncInterval = DEFAULT_SYNC_INTERVAL;
        private TraceLevel defaultTraceLevel = TraceLevel.MATCHED_ONLY;
        private boolean recordEvents = true;

        private Builder(URI baseUri, String mandatorId) {
            this.baseUri = baseUri;
            this.mandatorId = mandatorId;
        }

        public Builder apiKey(String apiKey) {
            this.apiKey = apiKey;
            return this;
        }

        public Builder bearerToken(String bearerToken) {
            this.bearerToken = bearerToken;
            return this;
        }

        public Builder apiKeyHeader(String apiKeyHeader) {
            this.apiKeyHeader = apiKeyHeader;
            return this;
        }

        public Builder connectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
            return this;
        }

        public Builder requestTimeout(Duration requestTimeout) {
            this.requestTimeout = requestTimeout;
            return this;
        }

        public Builder syncInterval(Duration syncInterval) {
            this.syncInterval = syncInterval;
            return this;
        }

        public Builder defaultTraceLevel(TraceLevel defaultTraceLevel) {
            this.defaultTraceLevel = defaultTraceLevel;
            return this;
        }

        public Builder recordEvents(boolean recordEvents) {
            this.recordEvents = recordEvents;
            return this;
        }

        public YggdrasilClientConfig build() {
            return new YggdrasilClientConfig(
                baseUri,
                mandatorId,
                apiKey,
                bearerToken,
                apiKeyHeader,
                connectTimeout,
                requestTimeout,
                syncInterval,
                defaultTraceLevel,
                recordEvents
            );
        }
    }
}
