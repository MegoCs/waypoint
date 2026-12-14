package io.github.megocs.waypoint.goal;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The foundation rule of the skill graph: a skill builds on its parent, so requiring a skill also
 * requires some command of every ancestor.
 */
public final class Prerequisites {

  private Prerequisites() {}

  /**
   * How well a parent must be known before a child can be taken to {@code childLevel}: one level
   * below the child, never less than beginner and never more than intermediate.
   */
  public static Proficiency levelFor(Proficiency childLevel) {
    if (childLevel == Proficiency.NONE) {
      throw new IllegalArgumentException("NONE needs no prerequisite");
    }
    Proficiency oneBelow = childLevel.previous();
    return Proficiency.lowerOf(
        Proficiency.higherOf(oneBelow, Proficiency.BEGINNER), Proficiency.INTERMEDIATE);
  }

  /**
   * Adds a {@link RequirementOrigin#PREREQUISITE} requirement for every ancestor that the given
   * requirements do not already cover. Explicit requirements are never lowered or replaced.
   */
  public static List<Requirement> expand(Collection<Requirement> requirements, SkillGraph graph) {
    Map<Integer, Requirement> bySkill = new LinkedHashMap<>();
    requirements.forEach(requirement -> bySkill.put(requirement.skillId(), requirement));

    for (Requirement requirement : requirements) {
      Skill skill = graph.get(requirement.skillId());
      Proficiency needed = levelFor(requirement.targetLevel());
      for (Skill ancestor : graph.ancestorsOf(skill.id())) {
        Proficiency level = needed;
        bySkill.merge(
            ancestor.id(),
            new Requirement(
                ancestor.id(),
                level,
                RequirementOrigin.PREREQUISITE,
                "Foundation for " + skill.name()),
            (existing, added) ->
                existing.origin() == RequirementOrigin.PREREQUISITE
                        && existing.targetLevel().isBelow(level)
                    ? added
                    : existing);
        needed = levelFor(needed);
      }
    }
    return List.copyOf(bySkill.values());
  }
}
