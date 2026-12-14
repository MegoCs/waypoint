package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * @param notice a message about this request, for example that the LLM coach was unavailable
 * @param steps finished steps first, then pending ones in the order to take them
 * @param changes the latest history entries, newest first
 */
record PathView(
    UUID id,
    int revision,
    @Nullable String notice,
    ProgressView progress,
    List<PathStepView> steps,
    List<PathChangeView> changes) {

  record ProgressView(
      int totalSteps,
      int completedSteps,
      int percentComplete,
      int hoursCompleted,
      int hoursRemaining,
      @Nullable LocalDate projectedCompletion,
      boolean complete,
      @Nullable UUID nextStepId) {

    static ProgressView of(Progress progress) {
      return new ProgressView(
          progress.totalSteps(),
          progress.completedSteps(),
          progress.percentComplete(),
          progress.hoursCompleted(),
          progress.hoursRemaining(),
          progress.projectedCompletion(),
          progress.isComplete(),
          progress.nextStepId());
    }
  }

  /**
   * @param next whether this is the step to work on now
   */
  record PathStepView(
      UUID id,
      int position,
      int skillId,
      String skillName,
      Proficiency fromLevel,
      Proficiency toLevel,
      PathStep.Status status,
      int baseHours,
      int estimatedHours,
      @Nullable Instant completedAt,
      @Nullable LocalDate projectedFinish,
      int addedInRevision,
      boolean next,
      GuidanceView guidance) {

    static PathStepView of(PathStep step, int position, Progress progress, SkillGraph graph) {
      return new PathStepView(
          step.id(),
          position,
          step.skillId(),
          graph.get(step.skillId()).name(),
          step.fromLevel(),
          step.toLevel(),
          step.status(),
          step.baseHours(),
          step.estimatedHours(),
          step.completedAt(),
          progress.projectedFinishOf(step.id()).orElse(null),
          step.addedInRevision(),
          step.id().equals(progress.nextStepId()),
          GuidanceView.of(step.guidance()));
    }
  }

  record GuidanceView(
      StepGuidance.Source source,
      List<String> focus,
      String practice,
      String doneWhen,
      @Nullable String transferNote) {

    static GuidanceView of(StepGuidance guidance) {
      return new GuidanceView(
          guidance.source(),
          guidance.focus(),
          guidance.practice(),
          guidance.doneWhen(),
          guidance.transferNote());
    }
  }

  /** The skill and level are absent for changes to the path as a whole. */
  record PathChangeView(
      int revision,
      PathChange.Kind kind,
      @Nullable Integer skillId,
      @Nullable String skillName,
      @Nullable Proficiency toLevel,
      String reason,
      Instant occurredAt) {

    static PathChangeView of(PathChange change, SkillGraph graph) {
      Integer skillId = change.skillId();
      return new PathChangeView(
          change.revision(),
          change.kind(),
          skillId,
          skillId == null ? null : graph.get(skillId).name(),
          change.toLevel(),
          change.reason(),
          change.occurredAt());
    }
  }

  static PathView of(PathReport report, SkillGraph graph) {
    LearningPath path = report.path();
    List<PathStepView> steps = new ArrayList<>();
    for (PathStep step : path.steps()) {
      steps.add(PathStepView.of(step, steps.size(), report.progress(), graph));
    }
    return new PathView(
        path.id(),
        path.revision(),
        report.notice(),
        ProgressView.of(report.progress()),
        steps,
        report.recentChanges().stream().map(change -> PathChangeView.of(change, graph)).toList());
  }
}
