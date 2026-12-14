package io.github.megocs.waypoint.agent;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the LLM integration ({@code waypoint.agent.*}).
 *
 * @param mode whether the LLM may be used at all
 * @param model the Claude model id
 * @param effort how hard the model should think; lower is faster and cheaper
 * @param maxTokens upper bound for one response
 * @param deadline the longest a caller waits for one agent operation, retries included
 * @param requestTimeout timeout of a single HTTP request to the LLM
 * @param maxRetries how often the SDK retries a failed request
 * @param refusalFallbacks whether to ask the API to answer with another model when the configured
 *     one declines a request; only some models support it
 */
@Validated
@ConfigurationProperties("waypoint.agent")
public record AgentProperties(
    @NotNull @DefaultValue("auto") Mode mode,
    @NotBlank @DefaultValue("claude-opus-5-5") String model,
    @NotNull @DefaultValue("low") Effort effort,
    @Min(256) @Max(32_000) @DefaultValue("8000") int maxTokens,
    @NotNull @DefaultValue("45s") Duration deadline,
    @NotNull @DefaultValue("30s") Duration requestTimeout,
    @Min(0) @Max(5) @DefaultValue("1") int maxRetries,
    @DefaultValue("true") boolean refusalFallbacks,
    @Valid @NotNull @DefaultValue CircuitBreaker circuitBreaker,
    @Valid @NotNull @DefaultValue FaultInjection faultInjection) {

  public enum Mode {
    /** Use the LLM when credentials are available, otherwise run on the rule-based fallback. */
    AUTO,
    /** Never call the LLM. */
    OFF
  }

  public enum Effort {
    LOW,
    MEDIUM,
    HIGH
  }

  /**
   * @param failureThreshold consecutive failed calls after which the LLM is no longer tried
   * @param openDuration how long to stay on the fallback before trying the LLM again
   */
  public record CircuitBreaker(
      @Min(1) @Max(100) @DefaultValue("3") int failureThreshold,
      @NotNull @DefaultValue("30s") Duration openDuration) {}

  /**
   * @param enabled whether LLM failures can be simulated through the API, for demos and drills
   */
  public record FaultInjection(@DefaultValue("false") boolean enabled) {}
}
