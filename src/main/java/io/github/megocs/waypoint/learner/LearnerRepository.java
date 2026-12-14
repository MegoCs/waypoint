package io.github.megocs.waypoint.learner;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Stores learners. Each method runs in the caller's transaction. */
public interface LearnerRepository {

  Optional<Learner> findById(UUID id);

  /** Learners ordered by name, without their skills, for pick lists. */
  List<Summary> findAllSummaries();

  void insert(Learner learner);

  /**
   * Writes the learner's current state.
   *
   * @throws StaleLearnerException when the learner was changed by someone else since it was loaded
   */
  void update(Learner learner);

  /** Deletes the learner and everything that belongs to it; returns whether it existed. */
  boolean deleteById(UUID id);

  record Summary(UUID id, String displayName, @Nullable String goalTitle, Instant createdAt) {}
}
