package io.github.megocs.waypoint.agent;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.ExecutorService;

/** A gateway wired as in production, around whatever {@link LlmClient} the test brings. */
final class AgentFixture implements AutoCloseable {

  static final Instant NOW = Instant.parse("2026-12-14T09:00:00Z");
  static final int FAILURE_THRESHOLD = 3;

  final AgentProperties properties;
  final CircuitBreaker circuitBreaker;
  final ExecutorService executor;
  final FaultInjector faults;
  final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  final AgentGateway gateway;

  private AgentFixture(LlmClient llm, AgentProperties properties) {
    var configuration = new AgentConfiguration();
    this.properties = properties;
    this.circuitBreaker = configuration.agentCircuitBreaker(properties);
    this.executor = configuration.agentExecutor();
    this.faults = new FaultInjector(properties);
    this.gateway =
        new AgentGateway(
            llm,
            circuitBreaker,
            executor,
            faults,
            meters,
            properties,
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  /** Generous timings, for tests that are not about time. */
  static AgentFixture around(LlmClient llm) {
    return around(llm, Duration.ofSeconds(10), Duration.ofMinutes(1));
  }

  static AgentFixture around(LlmClient llm, Duration deadline, Duration openDuration) {
    return new AgentFixture(llm, properties(deadline, openDuration, true));
  }

  static AgentProperties properties(
      Duration deadline, Duration openDuration, boolean faultInjection) {
    return new AgentProperties(
        AgentProperties.Mode.AUTO,
        "test-model",
        AgentProperties.Effort.LOW,
        1000,
        deadline,
        deadline,
        0,
        false,
        new AgentProperties.CircuitBreaker(FAILURE_THRESHOLD, openDuration),
        new AgentProperties.FaultInjection(faultInjection));
  }

  double calls(String operation, String outcome) {
    var counter =
        meters
            .find("waypoint.agent.calls")
            .tags("operation", operation, "outcome", outcome)
            .counter();
    return counter == null ? 0 : counter.count();
  }

  @Override
  public void close() {
    executor.shutdownNow();
  }
}
