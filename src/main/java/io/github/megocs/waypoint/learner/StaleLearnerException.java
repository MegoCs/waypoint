package io.github.megocs.waypoint.learner;

import java.util.UUID;

/** The learner was modified concurrently; the caller should reload and retry. */
public class StaleLearnerException extends RuntimeException {

  public StaleLearnerException(UUID learnerId) {
    super("Learner %s was changed by another request. Reload and try again.".formatted(learnerId));
  }
}
