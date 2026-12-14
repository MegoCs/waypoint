package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * A learning path as the API returns it: finished steps, then the steps still to take in order,
 * with progress and the history of changes.
 */
record PathView(
    UUID id,
    int revision,
    @Nullable String notice,
    ProgressView progress,
    List<StepView> steps,
    List<ChangeView> changes) {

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

  record StepView(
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
      StepGuidance guidance) {}

  record ChangeView(
      int revision,
      PathChange.Kind kind,
      @Nullable Integer skillId,
      @Nullable String skillName,
      @Nullable Proficiency toLevel,
      String reason,
      Instant occurredAt) {

    static ChangeView of(PathChange change, SkillGraph graph) {
      Integer skillId = change.skillId();
      return new ChangeView(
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
    Progress progress = report.progress();
    List<PathStep> ordered =
        Stream.concat(path.finishedSteps().stream(), path.pendingSteps().stream()).toList();
    List<StepView> steps =
        IntStream.range(0, ordered.size())
            .mapToObj(position -> {
              PathStep step = ordered.get(position);
              return new StepView(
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
                  step.guidance());
            })
            .toList();
    return new PathView(
        path.id(),
        path.revision(),
        report.notice(),
        ProgressView.of(progress),
        steps,
        report.recentChanges().stream().map(change -> ChangeView.of(change, graph)).toList());
  }
}
