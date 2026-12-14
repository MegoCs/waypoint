package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.GoalKind;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * @param skills sorted by skill name
 * @param goal {@code null} until the learner sets one
 */
record LearnerView(
    UUID id,
    String displayName,
    int weeklyHours,
    Instant createdAt,
    List<LearnerSkillView> skills,
    @Nullable GoalView goal) {

  record LearnerSkillView(
      int skillId, String skillName, Proficiency level, BigDecimal yearsOfExperience) {}

  record GoalView(GoalKind kind, String title, String description, GoalAnalysisView analysis) {}

  record GoalAnalysisView(GoalAnalysis.Source source, String summary, @Nullable String notice) {}

  static LearnerView of(Learner learner, SkillGraph graph) {
    List<LearnerSkillView> skills =
        learner.skills().stream()
            .map(skill ->
                new LearnerSkillView(
                    skill.skillId(),
                    graph.get(skill.skillId()).name(),
                    skill.level(),
                    skill.yearsOfExperience()))
            .sorted(
                Comparator.comparing(LearnerSkillView::skillName, String.CASE_INSENSITIVE_ORDER))
            .toList();
    GoalView goal =
        learner.goal().map(g -> goalView(g, learner.goalAnalysis().orElseThrow())).orElse(null);
    return new LearnerView(
        learner.id(),
        learner.displayName(),
        learner.weeklyHours(),
        learner.createdAt(),
        skills,
        goal);
  }

  private static GoalView goalView(Goal goal, GoalAnalysis analysis) {
    return new GoalView(
        goal.kind(),
        goal.title(),
        goal.description(),
        new GoalAnalysisView(analysis.source(), analysis.summary(), analysis.notice()));
  }
}
