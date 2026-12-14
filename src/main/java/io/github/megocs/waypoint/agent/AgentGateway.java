package io.github.megocs.waypoint.agent;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The single door to the LLM. Everything that makes an unreliable dependency safe to depend on
 * lives here, once: a deadline for the caller, a circuit breaker for outages, metrics, and the
 * translation of every failure into an {@link AgentResult.Unavailable} instead of an exception.
 */
@Component
public class AgentGateway {

  private static final Logger log = LoggerFactory.getLogger(AgentGateway.class);

  private final LlmClient llm;
  private final CircuitBreaker circuitBreaker;
  private final ExecutorService executor;
  private final FaultInjector faults;
  private final MeterRegistry meters;
  private final Duration deadline;
  private final Clock clock;
  private final AtomicReference<AgentStatus.@Nullable Failure> lastFailure =
      new AtomicReference<>();

  AgentGateway(
      LlmClient llm,
      CircuitBreaker agentCircuitBreaker,
      ExecutorService agentExecutor,
      FaultInjector faults,
      MeterRegistry meters,
      AgentProperties properties,
      Clock clock) {
    this.llm = llm;
    this.circuitBreaker = agentCircuitBreaker;
    this.executor = agentExecutor;
    this.faults = faults;
    this.meters = meters;
    this.deadline = properties.deadline();
    this.clock = clock;
  }

  /**
   * Asks the LLM and never throws: the caller always gets an answer or a reason.
   *
   * @param operation a short stable name for metrics and logs, such as {@code interpret-goal}
   */
  public <T> AgentResult<T> ask(String operation, LlmClient.Prompt prompt, Class<T> responseType) {
    if (!llm.isConfigured()) {
      count(operation, "not_configured");
      return new AgentResult.Unavailable<>(LlmException.Kind.NOT_CONFIGURED.description(), false);
    }
    if (!circuitBreaker.tryAcquirePermission()) {
      count(operation, "circuit_open");
      return new AgentResult.Unavailable<>(
          "the AI service has been failing, so it is being given a short rest", true);
    }

    Timer.Sample timing = Timer.start(meters);
    long startedNanos = System.nanoTime();
    Future<T> call;
    try {
      call =
          executor.submit(() -> {
            faults.beforeCall();
            return llm.complete(prompt, responseType);
          });
    } catch (RejectedExecutionException e) {
      return failed(
          timing,
          operation,
          startedNanos,
          new LlmException(LlmException.Kind.SERVER_ERROR, "The service is shutting down", e));
    }
    try {
      T answer = call.get(deadline.toMillis(), TimeUnit.MILLISECONDS);
      circuitBreaker.onSuccess(System.nanoTime() - startedNanos, TimeUnit.NANOSECONDS);
      finish(timing, operation, "answered");
      return new AgentResult.Answered<>(answer);
    } catch (TimeoutException e) {
      call.cancel(true);
      return failed(
          timing,
          operation,
          startedNanos,
          new LlmException(
              LlmException.Kind.TIMEOUT,
              "No answer within the %d s deadline".formatted(deadline.toSeconds())));
    } catch (ExecutionException e) {
      LlmException failure =
          e.getCause() instanceof LlmException llmException
              ? llmException
              : new LlmException(
                  LlmException.Kind.SERVER_ERROR,
                  "Unexpected failure in an agent call",
                  e.getCause());
      return failed(timing, operation, startedNanos, failure);
    } catch (InterruptedException e) {
      call.cancel(true);
      Thread.currentThread().interrupt();
      // The caller went away, which says nothing about the health of the LLM.
      circuitBreaker.releasePermission();
      finish(timing, operation, "interrupted");
      return new AgentResult.Unavailable<>("waiting for the AI service was interrupted", true);
    }
  }

  private <T> AgentResult<T> failed(
      Timer.Sample timing, String operation, long startedNanos, LlmException failure) {
    long elapsed = System.nanoTime() - startedNanos;
    LlmException.Kind kind = failure.kind();
    if (kind.isOutage()) {
      circuitBreaker.onError(elapsed, TimeUnit.NANOSECONDS, failure);
    } else {
      // The service answered; this request just could not be served. Not a sign of an outage.
      circuitBreaker.onSuccess(elapsed, TimeUnit.NANOSECONDS);
    }
    finish(timing, operation, kind.name().toLowerCase(Locale.ROOT));
    lastFailure.set(new AgentStatus.Failure(operation, kind.description(), Instant.now(clock)));
    log.warn("Agent call '{}' failed ({}): {}", operation, kind, failure.getMessage());
    return new AgentResult.Unavailable<>(kind.description(), kind.isRetryable());
  }

  private void finish(Timer.Sample timing, String operation, String outcome) {
    timing.stop(
        meters.timer("waypoint.agent.call.duration", "operation", operation, "outcome", outcome));
    count(operation, outcome);
  }

  private void count(String operation, String outcome) {
    meters.counter("waypoint.agent.calls", "operation", operation, "outcome", outcome).increment();
  }

  public AgentStatus status() {
    FaultInjector.Fault injected = faults.isEnabled() ? faults.current() : null;
    if (!llm.isConfigured()) {
      return new AgentStatus(
          AgentStatus.State.OFF,
          llm.model(),
          "No AI is configured. Goals are interpreted by rules and steps carry standard guidance.",
          lastFailure.get(),
          injected);
    }
    return switch (circuitBreaker.getState()) {
      case CLOSED, HALF_OPEN, DISABLED, METRICS_ONLY ->
          new AgentStatus(
              AgentStatus.State.ONLINE,
              llm.model(),
              "The AI interprets goals and tailors steps.",
              lastFailure.get(),
              injected);
      case OPEN, FORCED_OPEN ->
          new AgentStatus(
              AgentStatus.State.DEGRADED,
              llm.model(),
              "The AI has been failing. Rules are answering instead; it will be tried again shortly.",
              lastFailure.get(),
              injected);
    };
  }
}
