package io.github.megocs.waypoint.learner;

/** The key is not the learner's. Does not carry the key, so that no log or response can show it. */
public class WrongAccessKeyException extends RuntimeException {

  public WrongAccessKeyException() {
    super("This access key does not open this learner.");
  }
}
