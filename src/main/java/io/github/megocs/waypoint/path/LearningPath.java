package io.github.megocs.waypoint.path;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import io.github.megocs.waypoint.gap.Effort;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * A learner's path: finished steps in the order they were finished, then pending steps in the order
 * they should be taken. The aggregate root for steps and for the history of changes to them.
 *
 * <p>The path never decides <em>what</em> should be learned; the planner does. The path decides
 * what that means for the steps it already has: finished work is kept, pending work that is still
 * wanted keeps its identity and tailoring, and every addition or removal is recorded with a reason.
 */
public final class LearningPath {

  private final UUID id;
  private final UUID learnerId;
  private final Instant createdAt;
  private int revision;
  private List<PathStep> steps;
  private final List<PathChange> unsavedChanges = new ArrayList<>();

  private LearningPath(
      UUID id, UUID learnerId, Instant createdAt, int revision, List<PathStep> steps) {
    this.id = id;
    this.learnerId = learnerId;
    this.createdAt = createdAt;
    this.revision = revision;
    this.steps = List.copyOf(steps);
  }

  /** An empty path that has not been planned yet. */
  public static LearningPath start(UUID id, UUID learnerId, Instant now) {
    return new LearningPath(id, learnerId, now, 0, List.of());
  }

  public static LearningPath restore(
      UUID id, UUID learnerId, Instant createdAt, int revision, List<PathStep> steps) {
    return new LearningPath(id, learnerId, createdAt, revision, steps);
  }

  /**
   * Brings the pending steps in line with what the planner now wants.
   *
   * @param drafts every step still to be taken, in the order to take them
   * @param reason why the path is being planned, in the learner's terms
   * @return whether the set of steps changed
   */
  public boolean replan(
      List<StepDraft> drafts, String reason, Supplier<UUID> newStepId, Instant now) {
    return replan(drafts, reason, newStepId, now, true);
  }

  /**
   * Replans after a change that the coach's earlier advice does not survive, such as a different
   * goal. Pending steps that stay on the path go back to standard guidance and the planner's
   * estimate, and can be tailored again.
   *
   * @return whether the set of steps changed
   */
  public boolean replanDroppingAdvice(
      List<StepDraft> drafts, String reason, Supplier<UUID> newStepId, Instant now) {
    return replan(drafts, reason, newStepId, now, false);
  }

  private boolean replan(
      List<StepDraft> drafts,
      String reason,
      Supplier<UUID> newStepId,
      Instant now,
      boolean keepTailoring) {
    Set<StepKey> wanted = drafts.stream().map(StepDraft::key).collect(Collectors.toSet());
    Map<StepKey, PathStep> pendingByKey =
        steps.stream().filter(PathStep::isPending).collect(toMap(PathStep::key, identity()));

    // A finished step the planner wants again (the learner lowered their level) is reopened below.
    List<PathStep> finished =
        steps.stream().filter(step -> step.isDone() && !wanted.contains(step.key())).toList();
    List<StepKey> removed =
        steps.stream()
            .filter(PathStep::isPending)
            .map(PathStep::key)
            .filter(key -> !wanted.contains(key))
            .toList();
    List<StepKey> added =
        drafts.stream().map(StepDraft::key).filter(key -> !pendingByKey.containsKey(key)).toList();

    boolean firstPlan = revision == 0;
    boolean changed = firstPlan || !added.isEmpty() || !removed.isEmpty();
    int planRevision = changed ? revision + 1 : revision;

    List<PathStep> next = new ArrayList<>(finished);
    for (StepDraft draft : drafts) {
      PathStep kept = pendingByKey.get(draft.key());
      if (kept == null) {
        next.add(PathStep.planned(newStepId.get(), draft, planRevision));
      } else if (keepTailoring || kept.guidance().isStandard()) {
        next.add(refreshed(kept, draft));
      } else {
        next.add(untailored(kept, draft, reason, planRevision, now));
      }
    }
    this.steps = List.copyOf(next);
    this.revision = planRevision;

    if (firstPlan) {
      String summary = "%s (%d steps)".formatted(reason, drafts.size());
      record(PathChange.ofPath(planRevision, PathChange.Kind.PATH_CREATED, summary, now));
    } else {
      added.forEach(key ->
          record(PathChange.ofStep(planRevision, PathChange.Kind.STEP_ADDED, key, reason, now)));
      removed.forEach(key ->
          record(PathChange.ofStep(planRevision, PathChange.Kind.STEP_REMOVED, key, reason, now)));
    }
    return changed;
  }

  /**
   * Standard steps follow the planner's latest estimate; tailored steps keep what the coach said.
   */
  private static PathStep refreshed(PathStep kept, StepDraft draft) {
    return kept.guidance().isStandard()
        ? kept.with(draft.guidance(), draft.effort().estimatedHours())
        : kept;
  }

  private PathStep untailored(
      PathStep kept, StepDraft draft, String reason, int planRevision, Instant now) {
    int hours = draft.effort().estimatedHours();
    if (hours != kept.estimatedHours()) {
      record(
          PathChange.ofStep(
              planRevision,
              PathChange.Kind.EFFORT_ADJUSTED,
              kept.key(),
              "%d h instead of %d h. The earlier advice no longer applies (%s)"
                  .formatted(hours, kept.estimatedHours(), reason),
              now));
    }
    return kept.with(draft.guidance(), hours);
  }

  /**
   * Marks a step as done. Completing a step that is already done changes nothing, so a repeated
   * request is harmless.
   *
   * @return the step as it now is
   */
  public PathStep complete(UUID stepId, Instant now) {
    PathStep step = step(stepId).orElseThrow(() -> new StepNotFoundException(stepId));
    if (step.isDone()) {
      return step;
    }
    PathStep done = step.completedAt(now);
    List<PathStep> next = new ArrayList<>(steps.stream().filter(PathStep::isDone).toList());
    next.add(done);
    steps.stream()
        .filter(other -> other.isPending() && !other.id().equals(stepId))
        .forEach(next::add);
    this.steps = List.copyOf(next);
    record(
        PathChange.ofStep(
            revision, PathChange.Kind.STEP_COMPLETED, done.key(), "Marked as done", now));
    return done;
  }

  /**
   * Replaces the guidance of pending steps with tailored guidance and applies the effort reduction
   * that comes with it. An estimate is only ever lowered, and never by more than {@link
   * Effort#MAX_REDUCTION_PERCENT}, whatever the coach claims.
   *
   * @return how many steps were tailored
   */
  public int tailor(Map<StepKey, StepCoach.Advice> adviceByStep, Instant now) {
    int tailored = 0;
    List<PathStep> next = new ArrayList<>(steps.size());
    for (PathStep step : steps) {
      StepCoach.Advice advice = adviceByStep.get(step.key());
      if (advice == null || step.isDone()) {
        next.add(step);
        continue;
      }
      int percent = Math.clamp(advice.effortReductionPercent(), 0, Effort.MAX_REDUCTION_PERCENT);
      int reduced = Math.max(1, Math.round(step.baseHours() * (100 - percent) / 100f));
      int hours = Math.min(step.estimatedHours(), reduced);
      if (hours != step.estimatedHours()) {
        String why =
            Optional.ofNullable(advice.guidance().transferNote())
                .orElse("The coach expects this to go faster for you");
        record(
            PathChange.ofStep(
                revision,
                PathChange.Kind.EFFORT_ADJUSTED,
                step.key(),
                "%d h instead of %d h. %s".formatted(hours, step.estimatedHours(), why),
                now));
      }
      next.add(step.with(advice.guidance(), hours));
      tailored++;
    }
    this.steps = List.copyOf(next);
    return tailored;
  }

  private void record(PathChange change) {
    unsavedChanges.add(change);
  }

  /** Changes made since the path was loaded; the repository appends them and clears the list. */
  public List<PathChange> drainUnsavedChanges() {
    List<PathChange> drained = List.copyOf(unsavedChanges);
    unsavedChanges.clear();
    return drained;
  }

  public Optional<PathStep> step(UUID stepId) {
    return steps.stream().filter(step -> step.id().equals(stepId)).findFirst();
  }

  /** The step to work on now: the first pending one. */
  public Optional<PathStep> nextStep() {
    return steps.stream().filter(PathStep::isPending).findFirst();
  }

  public List<PathStep> pendingSteps() {
    return steps.stream().filter(PathStep::isPending).toList();
  }

  public List<PathStep> finishedSteps() {
    return steps.stream()
        .filter(PathStep::isDone)
        .sorted(Comparator.comparing(PathStep::completedAt))
        .toList();
  }

  public List<PathStep> steps() {
    return steps;
  }

  public UUID id() {
    return id;
  }

  public UUID learnerId() {
    return learnerId;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public int revision() {
    return revision;
  }
}
