package io.github.megocs.waypoint.agent;

import org.jspecify.annotations.Nullable;

/** Makes free text from the LLM fit to store and show. */
final class LlmText {

  private LlmText() {}

  /**
   * The text on one line, without control characters; empty when there is none. PostgreSQL refuses
   * NUL in text and JSON, so letting one through would fail the request that stores it.
   */
  static String tidy(@Nullable String text) {
    return text == null ? "" : text.replaceAll("[\\s\\p{Cntrl}]+", " ").strip();
  }
}
