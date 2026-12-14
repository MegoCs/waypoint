package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.skill.Proficiency;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** A skill the learner says they have, how well, and for how long they have used it. */
public record LearnerSkill(int skillId, Proficiency level, BigDecimal yearsOfExperience) {

  public static final BigDecimal MAX_YEARS = BigDecimal.valueOf(60);

  public LearnerSkill {
    if (level == Proficiency.NONE) {
      throw new IllegalArgumentException("A skill in a profile must be at least BEGINNER");
    }
    yearsOfExperience = yearsOfExperience.setScale(1, RoundingMode.HALF_UP);
    if (yearsOfExperience.signum() < 0 || yearsOfExperience.compareTo(MAX_YEARS) > 0) {
      throw new IllegalArgumentException("Years of experience must be between 0 and " + MAX_YEARS);
    }
  }

  public LearnerSkill atLevel(Proficiency newLevel) {
    return new LearnerSkill(skillId, newLevel, yearsOfExperience);
  }
}
