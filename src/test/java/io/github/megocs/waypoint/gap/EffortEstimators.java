package io.github.megocs.waypoint.gap;

import io.github.megocs.waypoint.skill.SkillGraphs;

/** The estimator over the shipped skill graph, for tests outside this package. */
public final class EffortEstimators {

  /** Stateless, so every test can share it. */
  public static final EffortEstimator REAL = new EffortEstimator(SkillGraphs.REAL);

  private EffortEstimators() {}
}
