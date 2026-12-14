package io.github.megocs.waypoint.goal;

import io.github.megocs.waypoint.skill.Proficiency;
import java.util.Map;

/**
 * Turns a goal into the skills it requires. Implementations must always answer: an interpreter that
 * depends on something that can fail (an LLM) falls back rather than throwing.
 */
public interface GoalInterpreter {

  /**
   * @param goal what the learner wants to reach
   * @param knownSkills the learner's current level per skill id, as context for setting targets
   */
  GoalInterpretation interpret(Goal goal, Map<Integer, Proficiency> knownSkills);
}
