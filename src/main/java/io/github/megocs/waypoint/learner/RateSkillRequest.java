package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.skill.LearnableLevel;
import io.github.megocs.waypoint.skill.Proficiency;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import org.hibernate.validator.constraints.Range;
import org.jspecify.annotations.Nullable;

record RateSkillRequest(
    @NotNull @LearnableLevel Proficiency level,
    @Range(min = 0, max = 60) @Nullable BigDecimal yearsOfExperience) {

  LearnerSkill toLearnerSkill(int skillId) {
    return new LearnerSkill(
        skillId, level, yearsOfExperience == null ? BigDecimal.ZERO : yearsOfExperience);
  }
}
