package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.skill.Proficiency;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * One entry in a path's history: what happened and why. The history is what lets the service answer
 * "what changed?" after a replan instead of silently presenting a different path.
 *
 * @param revision the path revision the change belongs to
 * @param skillId the skill of the affected step; absent for changes to the path as a whole
 */
public record PathChange(
    int revision,
    Kind kind,
    @Nullable Integer skillId,
    @Nullable Proficiency toLevel,
    String reason,
    Instant occurredAt) {

  public enum Kind {
    PATH_CREATED,
    STEP_ADDED,
    STEP_REMOVED,
    STEP_COMPLETED,
    EFFORT_ADJUSTED
  }

  static PathChange ofPath(int revision, Kind kind, String reason, Instant when) {
    return new PathChange(revision, kind, null, null, reason, when);
  }

  static PathChange ofStep(int revision, Kind kind, StepKey step, String reason, Instant when) {
    return new PathChange(revision, kind, step.skillId(), step.toLevel(), reason, when);
  }
}
