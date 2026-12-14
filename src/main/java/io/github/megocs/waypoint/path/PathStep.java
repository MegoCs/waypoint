package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.skill.Proficiency;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One step of a learning path: take a skill up exactly one level.
 *
 * @param baseHours hours for someone with no related knowledge
 * @param estimatedHours hours for this learner
 * @param addedInRevision the path revision that introduced the step
 */
public record PathStep(
    UUID id,
    int skillId,
    Proficiency toLevel,
    int baseHours,
    int estimatedHours,
    Status status,
    @Nullable Instant completedAt,
    int addedInRevision,
    StepGuidance guidance) {

  public enum Status {
    PENDING,
    DONE
  }

  public PathStep {
    if (toLevel == Proficiency.NONE) {
      throw new IllegalArgumentException("A step must lead to at least BEGINNER");
    }
    if ((status == Status.DONE) != (completedAt != null)) {
      throw new IllegalArgumentException("Exactly the DONE steps have a completion time");
    }
  }

  static PathStep planned(UUID id, StepDraft draft, int revision) {
    return new PathStep(
        id,
        draft.skill().id(),
        draft.toLevel(),
        draft.effort().baseHours(),
        draft.effort().estimatedHours(),
        Status.PENDING,
        null,
        revision,
        draft.guidance());
  }

  public StepKey key() {
    return new StepKey(skillId, toLevel);
  }

  public Proficiency fromLevel() {
    return toLevel.previous();
  }

  public boolean isDone() {
    return status == Status.DONE;
  }

  public boolean isPending() {
    return status == Status.PENDING;
  }

  PathStep completedAt(Instant when) {
    return new PathStep(
        id,
        skillId,
        toLevel,
        baseHours,
        estimatedHours,
        Status.DONE,
        when,
        addedInRevision,
        guidance);
  }

  PathStep with(StepGuidance newGuidance, int newEstimatedHours) {
    return new PathStep(
        id,
        skillId,
        toLevel,
        baseHours,
        newEstimatedHours,
        status,
        completedAt,
        addedInRevision,
        newGuidance);
  }
}
