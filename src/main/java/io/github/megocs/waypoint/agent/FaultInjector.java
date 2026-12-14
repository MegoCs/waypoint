package io.github.megocs.waypoint.agent;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/**
 * Simulates LLM failures on demand, so that the fallback behaviour can be demonstrated and drilled
 * without waiting for a real outage. Inert unless {@code waypoint.agent.fault-injection.enabled} is
 * set; faults are raised where the real call would be made, so the circuit breaker and metrics see
 * them exactly as they would see real ones.
 */
@Component
public class FaultInjector {

  public enum Fault {
    NONE,
    /** Every call fails immediately, as if the service answered 503. */
    OUTAGE,
    /** Every call hangs briefly and then times out. */
    TIMEOUT
  }

  private static final Duration SIMULATED_HANG = Duration.ofSeconds(2);

  private final boolean enabled;
  private final AtomicReference<Fault> fault = new AtomicReference<>(Fault.NONE);

  FaultInjector(AgentProperties properties) {
    this.enabled = properties.faultInjection().enabled();
  }

  public boolean isEnabled() {
    return enabled;
  }

  public Fault current() {
    return fault.get();
  }

  public void inject(Fault newFault) {
    if (!enabled) {
      throw new IllegalStateException("Fault injection is not enabled");
    }
    fault.set(newFault);
  }

  /** Raises the configured fault, if any, in place of a real LLM call. */
  void beforeCall() {
    switch (fault.get()) {
      case NONE -> {}
      case OUTAGE ->
          throw new LlmException(
              LlmException.Kind.SERVER_ERROR, "Injected fault: simulated outage (HTTP 503)");
      case TIMEOUT -> {
        try {
          Thread.sleep(SIMULATED_HANG);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
        throw new LlmException(LlmException.Kind.TIMEOUT, "Injected fault: simulated timeout");
      }
    }
  }
}
