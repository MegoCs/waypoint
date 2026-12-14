package io.github.megocs.waypoint.goal;

import java.util.List;

/** The outcome of interpreting a goal: the skills it requires and how that was worked out. */
public record GoalInterpretation(List<Requirement> requirements, GoalAnalysis analysis) {

  public GoalInterpretation {
    requirements = List.copyOf(requirements);
  }

  public GoalInterpretation withNotice(String notice) {
    return new GoalInterpretation(requirements, analysis.withNotice(notice));
  }
}
