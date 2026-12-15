package dev.yggdrasil.core.client;

/**
 * Unchecked exception thrown when communicating with or synchronizing from the Yggdrasil Control Plane fails.
 */
public final class YggdrasilClientException extends RuntimeException {

    private final int statusCode;
    private final String responseBody;

    public YggdrasilClientException(String message) {
        this(message, -1, null, null);
    }

    public YggdrasilClientException(String message, Throwable cause) {
        this(message, -1, null, cause);
    }

    public YggdrasilClientException(String message, int statusCode, String responseBody) {
        this(message, statusCode, responseBody, null);
    }

    public YggdrasilClientException(String message, int statusCode, String responseBody, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
        this.responseBody = responseBody;
    }

    public int statusCode() {
        return statusCode;
    }

    public String responseBody() {
        return responseBody;
    }
}
