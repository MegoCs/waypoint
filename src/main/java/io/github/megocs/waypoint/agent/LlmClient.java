package io.github.megocs.waypoint.agent;

/**
 * The one thing the service needs from an LLM: answer a prompt with an object of a given shape.
 * Keeps the vendor SDK in a single adapter and makes every agent feature testable without a
 * network.
 */
public interface LlmClient {

  /**
   * @param responseType a record describing the JSON the model must return
   * @throws LlmException when no usable answer could be obtained
   */
  <T> T complete(Prompt prompt, Class<T> responseType);

  /** Whether there is an LLM to call at all; {@code false} means every call would fail. */
  boolean isConfigured();

  /** The model answering, for display. */
  String model();

  /**
   * @param system the stable instructions and reference data
   * @param user the request-specific part, including any text that came from an end user
   */
  record Prompt(String system, String user) {}
}
