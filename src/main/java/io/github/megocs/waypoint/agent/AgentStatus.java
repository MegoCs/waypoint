package io.github.megocs.waypoint.agent;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Whether the agent features can currently use the LLM.
 *
 * @param state the one-word answer
 * @param model the model in use, or "none"
 * @param detail what the state means for the learner right now
 * @param lastFailure the most recent failed call, if any since startup
 * @param faultInjection the simulated fault in effect; absent when fault injection is not enabled
 */
public record AgentStatus(
    State state,
    String model,
    String detail,
    @Nullable Failure lastFailure,
    FaultInjector.@Nullable Fault faultInjection) {

  public enum State {
    /** The LLM is being used. */
    ONLINE,
    /** The LLM keeps failing; the service is running on its rule-based fallback for now. */
    DEGRADED,
    /** There is no LLM to use: switched off, or no credentials. */
    OFF
  }

  public record Failure(String operation, String reason, Instant at) {}
}
