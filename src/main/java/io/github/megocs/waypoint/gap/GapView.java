package io.github.megocs.waypoint.gap;

import io.github.megocs.waypoint.goal.RequirementOrigin;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * @param items one entry per required skill, open gaps first
 */
record GapView(String goalTitle, GapSummaryView summary, List<GapItemView> items) {

  record GapSummaryView(long missing, long partial, long met, int totalHours) {}

  record GapItemView(
      int skillId,
      String skillName,
      Proficiency currentLevel,
      @Nullable InferredFromView inferredFrom,
      Proficiency targetLevel,
      GapItem.Status status,
      RequirementOrigin origin,
      @Nullable String rationale,
      int estimatedHours) {

    static GapItemView of(GapItem item) {
      Skill source = item.known().inferredFrom();
      return new GapItemView(
          item.skill().id(),
          item.skill().name(),
          item.known().level(),
          source == null ? null : new InferredFromView(source.id(), source.name()),
          item.requirement().targetLevel(),
          item.status(),
          item.requirement().origin(),
          item.requirement().rationale(),
          item.estimatedHours());
    }
  }

  /** The stated skill that a current level was inferred from. */
  record InferredFromView(int skillId, String skillName) {}

  static GapView of(String goalTitle, GapAnalysis gap) {
    return new GapView(
        goalTitle,
        new GapSummaryView(
            gap.count(GapItem.Status.MISSING),
            gap.count(GapItem.Status.PARTIAL),
            gap.count(GapItem.Status.MET),
            gap.totalHours()),
        gap.items().stream().map(GapItemView::of).toList());
  }
}
