package io.github.megocs.waypoint.learner;

import java.util.UUID;

public class LearnerNotFoundException extends RuntimeException {

  public LearnerNotFoundException(UUID learnerId) {
    super("There is no learner with id " + learnerId);
  }
}
