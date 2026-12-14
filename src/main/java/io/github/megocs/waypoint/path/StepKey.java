package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.skill.Proficiency;

/** What a step is about: taking one skill up to one level. Unique within a path. */
public record StepKey(int skillId, Proficiency toLevel) {

  /**
   * The form used when a step has to be named in text, for example to an LLM: {@code 56:ADVANCED}.
   */
  public String asText() {
    return skillId + ":" + toLevel.name();
  }
}
