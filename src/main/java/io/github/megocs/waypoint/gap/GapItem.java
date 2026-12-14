package io.github.megocs.waypoint.gap;

import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import java.util.List;

/**
 * One required skill set against what the learner knows.
 *
 * @param known the learner's effective level, stated or inferred
 * @param estimatedHours study time to close this gap; zero when the requirement is already met
 */
public record GapItem(
    Skill skill, Requirement requirement, SkillLevels.Known known, int estimatedHours) {

  public enum Status {
    /** The learner has no command of the skill at all. */
    MISSING,
    /** The learner knows the skill, but not yet at the required level. */
    PARTIAL,
    /** Nothing to learn. */
    MET
  }

  public Status status() {
    if (known.level().isAtLeast(requirement.targetLevel())) {
      return Status.MET;
    }
    return known.level() == Proficiency.NONE ? Status.MISSING : Status.PARTIAL;
  }

  public boolean isOpen() {
    return status() != Status.MET;
  }

  /** The levels still to climb, lowest first; empty when the requirement is met. */
  public List<Proficiency> levelsToGain() {
    return known.level().levelsUpTo(requirement.targetLevel());
  }
}
