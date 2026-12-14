package io.github.megocs.waypoint.gap;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Estimates study time from the skill graph alone. The numbers are deliberate round figures, not
 * measurements: each level takes roughly twice the one before, foundations take longer than the
 * things built on them, and knowing a sibling skill shortens the early levels.
 */
@Component
public class EffortEstimator {

  private static final float FOUNDATION_FACTOR = 1.5f;

  private final SkillGraph graph;

  EffortEstimator(SkillGraph graph) {
    this.graph = graph;
  }

  /** Hours to take {@code skill} from the level below {@code toLevel} up to {@code toLevel}. */
  public Effort estimate(Skill skill, Proficiency toLevel, SkillLevels known) {
    return Effort.of(baseHours(skill, toLevel), siblingTransfer(skill, toLevel, known));
  }

  public int baseHours(Skill skill, Proficiency toLevel) {
    int hours =
        switch (toLevel) {
          case BEGINNER -> 10;
          case INTERMEDIATE -> 30;
          case ADVANCED -> 60;
          case EXPERT -> 120;
          case NONE -> throw new IllegalArgumentException("Nobody studies towards NONE");
        };
    return graph.isFoundation(skill.id()) ? Math.round(hours * FOUNDATION_FACTOR) : hours;
  }

  /**
   * Someone who is at least intermediate in a sibling (MySQL, when learning PostgreSQL) already has
   * the shared concepts, which helps most at the start and not at all past intermediate.
   */
  private Effort.@Nullable Transfer siblingTransfer(
      Skill skill, Proficiency toLevel, SkillLevels known) {
    int percent =
        switch (toLevel) {
          case BEGINNER -> 30;
          case INTERMEDIATE -> 15;
          default -> 0;
        };
    if (percent == 0) {
      return null;
    }
    List<Skill> knownSiblings =
        graph.siblingsOf(skill.id()).stream()
            .filter(sibling -> known.isStated(sibling.id()))
            .filter(sibling -> known.levelOf(sibling.id()).isAtLeast(Proficiency.INTERMEDIATE))
            .toList();
    if (knownSiblings.isEmpty()) {
      return null;
    }
    String parentName = graph.parentOf(skill.id()).map(Skill::name).orElseThrow();
    String siblingNames = String.join(", ", knownSiblings.stream().map(Skill::name).toList());
    return new Effort.Transfer(
        knownSiblings.stream().map(Skill::id).toList(),
        percent,
        "You already know %s, which shares its %s foundations with %s."
            .formatted(siblingNames, parentName, skill.name()));
  }
}
