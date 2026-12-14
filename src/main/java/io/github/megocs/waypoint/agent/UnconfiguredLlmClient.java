package io.github.megocs.waypoint.agent;

/** Stands in when there is no LLM to call, so the rest of the service needs no null checks. */
record UnconfiguredLlmClient(String reason) implements LlmClient {

  @Override
  public <T> T complete(Prompt prompt, Class<T> responseType) {
    throw new LlmException(LlmException.Kind.NOT_CONFIGURED, reason);
  }

  @Override
  public boolean isConfigured() {
    return false;
  }

  @Override
  public String model() {
    return "none";
  }
}
