package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.gap.EffortEstimators;
import io.github.megocs.waypoint.skill.SkillGraphs;

/** The planner over the shipped skill graph. */
public final class PathPlanners {

  /** Stateless, so every test can share it. */
  public static final PathPlanner REAL =
      new PathPlanner(SkillGraphs.REAL, EffortEstimators.REAL, new StandardGuidance());

  private PathPlanners() {}
}
