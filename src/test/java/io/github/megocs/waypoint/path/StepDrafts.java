package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.gap.Effort;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraphs;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Hand-made planner and coach output, for tests about what a path does with it. */
final class StepDrafts {

  private StepDrafts() {}

  static StepDraft draft(String skill, Proficiency toLevel, int hours) {
    return draft(skill, toLevel, hours, hours, null);
  }

  static StepDraft draft(
      String skill,
      Proficiency toLevel,
      int baseHours,
      int estimatedHours,
      @Nullable String transferNote) {
    return new StepDraft(
        SkillGraphs.skill(skill),
        toLevel,
        new Effort(baseHours, estimatedHours, null),
        guidance(StepGuidance.Source.RULES, transferNote));
  }

  static StepCoach.Advice advice(int effortReductionPercent) {
    return advice(effortReductionPercent, "Reuse what you know");
  }

  static StepCoach.Advice advice(int effortReductionPercent, @Nullable String transferNote) {
    return new StepCoach.Advice(
        guidance(StepGuidance.Source.AGENT, transferNote), effortReductionPercent);
  }

  private static StepGuidance guidance(StepGuidance.Source source, @Nullable String transferNote) {
    return new StepGuidance(
        source, List.of("First this", "Then that"), "Build it", "It works", transferNote);
  }
}
