package io.github.megocs.waypoint.agent;

/**
 * The outcome of asking the agent for something: an answer, or the reason there is none. Sealed, so
 * every caller has to decide what to do when the LLM does not answer; there is no exception to
 * forget to catch.
 */
public sealed interface AgentResult<T> {

  record Answered<T>(T value) implements AgentResult<T> {}

  /**
   * @param reason why there is no answer, phrased to complete "…because …" for the learner
   * @param retryable whether asking again later could succeed without anyone changing anything
   */
  record Unavailable<T>(String reason, boolean retryable) implements AgentResult<T> {}
}
