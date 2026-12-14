package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.skill.LearnableLevel;
import io.github.megocs.waypoint.skill.Proficiency;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.hibernate.validator.constraints.Range;
import org.jspecify.annotations.Nullable;

/**
 * @param skills what the learner already knows; may be left out and filled in later
 */
record RegisterLearnerRequest(
    @NotBlank @Size(max = Learner.MAX_NAME_LENGTH) String displayName,
    @NotNull @Range(min = Learner.MIN_WEEKLY_HOURS, max = Learner.MAX_WEEKLY_HOURS)
        Integer weeklyHours,
    @Nullable List<@NotNull @Valid StatedSkill> skills) {

  record StatedSkill(
      @NotNull Integer skillId,
      @NotNull @LearnableLevel Proficiency level,
      @Range(min = 0, max = 60) @Nullable BigDecimal yearsOfExperience) {

    LearnerSkill toLearnerSkill() {
      return new LearnerSkill(
          skillId, level, yearsOfExperience == null ? BigDecimal.ZERO : yearsOfExperience);
    }
  }

  List<LearnerSkill> learnerSkills() {
    return skills == null ? List.of() : skills.stream().map(StatedSkill::toLearnerSkill).toList();
  }
}
