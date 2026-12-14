package io.github.megocs.waypoint.gap;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What a learner effectively knows: the levels they stated, plus what those imply. Someone who
 * knows a skill has, by the graph's foundation rule, at least a working command of what it builds
 * on, even if they never listed it. This is how the service avoids teaching Spring Boot developers
 * the basics of Java.
 */
public final class SkillLevels {

  private final SkillGraph graph;
  private final Map<Integer, Proficiency> stated;

  private SkillLevels(SkillGraph graph, Map<Integer, Proficiency> stated) {
    this.graph = graph;
    this.stated = Map.copyOf(stated);
  }

  public static SkillLevels of(Map<Integer, Proficiency> statedLevels, SkillGraph graph) {
    return new SkillLevels(graph, statedLevels);
  }

  /** The level known for a skill and, when it was inferred, the skill it was inferred from. */
  public record Known(Proficiency level, @Nullable Skill inferredFrom) {

    public boolean isInferred() {
      return inferredFrom != null;
    }
  }

  public Known of(int skillId) {
    Proficiency own = stated.getOrDefault(skillId, Proficiency.NONE);
    Optional<Known> implied =
        graph.descendantsOf(skillId).stream()
            .filter(descendant -> stated.containsKey(descendant.id()))
            .map(descendant -> new Known(impliedBy(stated.get(descendant.id())), descendant))
            .max(Comparator.comparing(Known::level));
    return implied.filter(inferred -> own.isBelow(inferred.level())).orElse(new Known(own, null));
  }

  public Proficiency levelOf(int skillId) {
    return of(skillId).level();
  }

  /** Whether the learner stated a level for this skill themselves. */
  public boolean isStated(int skillId) {
    return stated.containsKey(skillId);
  }

  /**
   * What knowing a skill at {@code level} implies about its foundations: advanced or expert command
   * implies an intermediate foundation, anything less implies a beginner one.
   */
  private static Proficiency impliedBy(Proficiency level) {
    return level.isAtLeast(Proficiency.ADVANCED) ? Proficiency.INTERMEDIATE : Proficiency.BEGINNER;
  }
}
