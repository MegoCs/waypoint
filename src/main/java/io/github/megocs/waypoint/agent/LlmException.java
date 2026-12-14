package io.github.megocs.waypoint.agent;

import org.jspecify.annotations.Nullable;

/** An LLM call that produced no usable answer, classified by what went wrong. */
public class LlmException extends RuntimeException {

  public enum Kind {
    /** No credentials, or the LLM is switched off. */
    NOT_CONFIGURED("the AI service is not configured", false),
    UNAUTHORIZED("the AI service rejected the configured credentials", true),
    RATE_LIMITED("the AI service is rate limiting requests", true),
    OVERLOADED("the AI service is overloaded", true),
    SERVER_ERROR("the AI service reported an error", true),
    CONNECTION("the AI service could not be reached", true),
    TIMEOUT("the AI service took too long to answer", true),
    /** The request itself was rejected (4xx); retrying the same request will not help. */
    REQUEST_REJECTED("the AI service rejected the request", false),
    /** The model declined to answer this particular request. */
    REFUSED("the AI declined to answer this request", false),
    /** The answer was cut off or did not have the required shape. */
    INVALID_RESPONSE("the AI returned an answer that could not be used", false);

    private final String description;
    private final boolean outage;

    Kind(String description, boolean outage) {
      this.description = description;
      this.outage = outage;
    }

    /** A phrase that completes "…because …" in a message to the learner. */
    public String description() {
      return description;
    }

    /**
     * Whether this says something about the service's health rather than about one request. Only
     * outages count towards opening the circuit breaker.
     */
    public boolean isOutage() {
      return outage;
    }

    /**
     * Whether asking again later could succeed on its own. Outages pass, and an unusable answer is
     * unlikely to come out the same way twice; credentials stay rejected until someone replaces
     * them.
     */
    public boolean isRetryable() {
      return switch (this) {
        case RATE_LIMITED, OVERLOADED, SERVER_ERROR, CONNECTION, TIMEOUT, INVALID_RESPONSE -> true;
        case NOT_CONFIGURED, UNAUTHORIZED, REQUEST_REJECTED, REFUSED -> false;
      };
    }
  }

  private final Kind kind;

  public LlmException(Kind kind, String message) {
    this(kind, message, null);
  }

  public LlmException(Kind kind, String message, @Nullable Throwable cause) {
    super(message, cause);
    this.kind = kind;
  }

  public Kind kind() {
    return kind;
  }
}
