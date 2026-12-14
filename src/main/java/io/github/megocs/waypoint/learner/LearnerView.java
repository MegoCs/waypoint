package io.github.megocs.waypoint.learner;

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

/** A learner's profile as the API returns it, with skill names resolved. */
record LearnerView(
    UUID id,
    String displayName,
    int weeklyHours,
    Instant createdAt,
    List<ProfileSkillView> skills,
    @Nullable GoalView goal) {

  record ProfileSkillView(
      int skillId, String skillName, Proficiency level, BigDecimal yearsOfExperience) {}

  record GoalView(
      GoalKind kind, String title, String description, @Nullable AnalysisView analysis) {}

  record AnalysisView(GoalAnalysis.Source source, String summary, @Nullable String notice) {}

  static LearnerView of(Learner learner, SkillGraph graph) {
    List<ProfileSkillView> skills =
        learner.skills().stream()
            .map(skill ->
                new ProfileSkillView(
                    skill.skillId(),
                    graph.get(skill.skillId()).name(),
                    skill.level(),
                    skill.yearsOfExperience()))
            .sorted(
                Comparator.comparing(ProfileSkillView::skillName, String.CASE_INSENSITIVE_ORDER))
            .toList();
    GoalView goal =
        learner
            .goal()
            .map(current ->
                new GoalView(
                    current.kind(),
                    current.title(),
                    current.description(),
                    learner
                        .goalAnalysis()
                        .map(analysis ->
                            new AnalysisView(
                                analysis.source(), analysis.summary(), analysis.notice()))
                        .orElse(null)))
            .orElse(null);
    return new LearnerView(
        learner.id(),
        learner.displayName(),
        learner.weeklyHours(),
        learner.createdAt(),
        skills,
        goal);
  }
}
