package io.github.megocs.waypoint.goal;

import io.github.megocs.waypoint.skill.Proficiency;
import org.jspecify.annotations.Nullable;

/** One skill a goal calls for, the level it calls for, and where that claim came from. */
public record Requirement(
    int skillId, Proficiency targetLevel, RequirementOrigin origin, @Nullable String rationale) {

  public static final int MAX_RATIONALE_LENGTH = 300;

  public Requirement {
    if (targetLevel == Proficiency.NONE) {
      throw new IllegalArgumentException("A requirement must ask for at least BEGINNER");
    }
    if (rationale != null) {
      rationale = rationale.strip();
      if (rationale.isEmpty()) {
        rationale = null;
      } else if (rationale.length() > MAX_RATIONALE_LENGTH) {
        rationale = rationale.substring(0, MAX_RATIONALE_LENGTH - 1).stripTrailing() + "…";
      }
    }
  }

  public Requirement withTargetLevel(Proficiency level) {
    return new Requirement(skillId, level, origin, rationale);
  }
}
