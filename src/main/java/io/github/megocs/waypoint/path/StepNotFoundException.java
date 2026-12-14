package io.github.megocs.waypoint.path;

import java.util.UUID;

public class StepNotFoundException extends RuntimeException {

  public StepNotFoundException(UUID stepId) {
    super(
        "There is no step with id %s in this path. The path may have been replanned since you loaded it."
            .formatted(stepId));
  }
}
