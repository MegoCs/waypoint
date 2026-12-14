package io.github.megocs.waypoint.learner;

/** The operation needs the learner to have a goal, and they have not set one yet. */
public class GoalRequiredException extends RuntimeException {

  public GoalRequiredException() {
    super("Set a goal first: there is nothing to measure a gap or plan a path against yet.");
  }
}
