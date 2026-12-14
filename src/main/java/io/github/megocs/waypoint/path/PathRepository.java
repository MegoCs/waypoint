package io.github.megocs.waypoint.path;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stores learning paths and their history. Each method runs in the caller's transaction. */
public interface PathRepository {

  Optional<LearningPath> findByLearnerId(UUID learnerId);

  /**
   * Loads the path and locks it until the transaction ends, so that two requests changing the same
   * path run one after the other instead of overwriting each other.
   */
  Optional<LearningPath> findByLearnerIdForUpdate(UUID learnerId);

  /** Writes the path's steps and appends the changes recorded since it was loaded. */
  void save(LearningPath path);

  /** The latest changes, newest first. */
  List<PathChange> findRecentChanges(UUID pathId, int limit);
}
