package io.github.megocs.waypoint.learner;

import java.util.Optional;
import java.util.UUID;

/** Stores learners. Each method runs in the caller's transaction. */
public interface LearnerRepository {

  Optional<Learner> findById(UUID id);

  /**
   * Loads the learner and locks them until the transaction ends. Whoever changes a learner's path
   * takes this lock before the path's own, the order in which a profile change reaches the path;
   * the other order could deadlock with one.
   */
  Optional<Learner> findByIdForUpdate(UUID id);

  void insert(Learner learner);

  /**
   * Writes the learner's current state.
   *
   * @throws StaleLearnerException when the learner was changed by someone else since it was loaded
   */
  void update(Learner learner);

  /** Deletes the learner and everything that belongs to it; returns whether it existed. */
  boolean deleteById(UUID id);
}
