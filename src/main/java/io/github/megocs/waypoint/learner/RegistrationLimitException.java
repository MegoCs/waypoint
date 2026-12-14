package io.github.megocs.waypoint.learner;

import java.time.Duration;

/** More learners are registering than the service accepts in one period. */
public class RegistrationLimitException extends RuntimeException {

  private final Duration retryAfter;

  RegistrationLimitException(Duration retryAfter) {
    super("Too many learners are registering at the moment. Please try again shortly.");
    this.retryAfter = retryAfter;
  }

  /** The longest it can take until registrations are accepted again. */
  public Duration retryAfter() {
    return retryAfter;
  }
}
