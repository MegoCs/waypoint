package io.github.megocs.waypoint.path;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Where a learner stands on their path.
 *
 * <p>Dates are projected from today and the hours still to do, never from a fixed calendar, so a
 * missed day or week moves the projection instead of putting the learner "behind".
 *
 * @param projectedCompletion when the last pending step should be finished; absent when nothing is
 *     pending
 * @param projectedFinishByStep the projected finish date of each pending step, in path order
 */
public record Progress(
    int totalSteps,
    int completedSteps,
    int hoursCompleted,
    int hoursRemaining,
    @Nullable UUID nextStepId,
    @Nullable LocalDate projectedCompletion,
    Map<UUID, LocalDate> projectedFinishByStep) {

  private static final int DAYS_PER_WEEK = 7;

  public static Progress of(LearningPath path, int weeklyHours, LocalDate today) {
    int hoursCompleted = path.finishedSteps().stream().mapToInt(PathStep::estimatedHours).sum();

    Map<UUID, LocalDate> finishByStep = new LinkedHashMap<>();
    int cumulativeHours = 0;
    for (PathStep step : path.pendingSteps()) {
      cumulativeHours += step.estimatedHours();
      finishByStep.put(step.id(), today.plusDays(daysFor(cumulativeHours, weeklyHours)));
    }

    return new Progress(
        path.steps().size(),
        path.finishedSteps().size(),
        hoursCompleted,
        cumulativeHours,
        path.nextStep().map(PathStep::id).orElse(null),
        cumulativeHours == 0 ? null : today.plusDays(daysFor(cumulativeHours, weeklyHours)),
        finishByStep);
  }

  private static long daysFor(int hours, int weeklyHours) {
    return (long) Math.ceil((double) hours * DAYS_PER_WEEK / weeklyHours);
  }

  /** Share of the path's hours that is done; 100 only when no step is left. */
  public int percentComplete() {
    if (isComplete()) {
      return 100;
    }
    int totalHours = hoursCompleted + hoursRemaining;
    return Math.min(99, Math.round(100f * hoursCompleted / totalHours));
  }

  /** Whether every step is done, which means the goal's requirements are met. */
  public boolean isComplete() {
    return nextStepId == null;
  }

  public Optional<LocalDate> projectedFinishOf(UUID stepId) {
    return Optional.ofNullable(projectedFinishByStep.get(stepId));
  }
}
