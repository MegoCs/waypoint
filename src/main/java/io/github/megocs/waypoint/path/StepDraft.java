package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.gap.Effort;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;

/** A step the planner wants in the path, before it has an identity or a place in history. */
public record StepDraft(Skill skill, Proficiency toLevel, Effort effort, StepGuidance guidance) {

  public StepKey key() {
    return new StepKey(skill.id(), toLevel);
  }
}
