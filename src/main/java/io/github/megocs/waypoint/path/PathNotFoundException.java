package io.github.megocs.waypoint.path;

import java.util.UUID;

public class PathNotFoundException extends RuntimeException {

  public PathNotFoundException(UUID learnerId) {
    super("Learner %s has no learning path yet. Generate one first.".formatted(learnerId));
  }
}
