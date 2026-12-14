package io.github.megocs.waypoint.goal;

import io.github.megocs.waypoint.skill.Proficiency;
import java.util.List;

/** A ready-made goal with the skills it typically takes. Needs no LLM to apply. */
public record GoalTemplate(
    String id,
    GoalKind kind,
    String title,
    String description,
    List<String> keywords,
    List<SkillTarget> skills) {

  public GoalTemplate {
    keywords = List.copyOf(keywords);
    skills = List.copyOf(skills);
  }

  /** A skill of the graph and the level the template asks for. */
  public record SkillTarget(int skillId, Proficiency level) {}

  public Goal toGoal() {
    return new Goal(kind, title, description);
  }

  public List<Requirement> toRequirements(RequirementOrigin origin) {
    return skills.stream()
        .map(target ->
            new Requirement(target.skillId(), target.level(), origin, "Typical for " + title))
        .toList();
  }
}
