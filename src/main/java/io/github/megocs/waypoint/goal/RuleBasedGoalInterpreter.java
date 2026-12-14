package io.github.megocs.waypoint.goal;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Interprets a goal without an LLM: the best-matching template plus every skill the goal names.
 * Deterministic and always available, which makes it the fallback behind the agent.
 */
@Component
public class RuleBasedGoalInterpreter implements GoalInterpreter {

  /** The level asked for when a goal names a skill without saying how well it must be known. */
  private static final Proficiency DEFAULT_TARGET = Proficiency.INTERMEDIATE;

  private final SkillGraph graph;
  private final GoalCatalog catalog;

  RuleBasedGoalInterpreter(SkillGraph graph, GoalCatalog catalog) {
    this.graph = graph;
    this.catalog = catalog;
  }

  @Override
  public GoalInterpretation interpret(Goal goal, Map<Integer, Proficiency> knownSkills) {
    Map<Integer, Requirement> requirements = new LinkedHashMap<>();

    Optional<GoalTemplate> template = catalog.bestMatch(goal);
    template.ifPresent(matched ->
        matched
            .toRequirements(RequirementOrigin.RULES)
            .forEach(requirement -> requirements.put(requirement.skillId(), requirement)));

    Set<Skill> mentioned = SkillMentions.in(goal.text(), graph);
    for (Skill skill : mentioned) {
      requirements.merge(
          skill.id(),
          new Requirement(
              skill.id(), DEFAULT_TARGET, RequirementOrigin.RULES, "Named in your goal"),
          (fromTemplate, named) ->
              new Requirement(
                  skill.id(),
                  fromTemplate.targetLevel(),
                  RequirementOrigin.RULES,
                  "Named in your goal"));
    }

    return new GoalInterpretation(
        List.copyOf(requirements.values()),
        new GoalAnalysis(
            GoalAnalysis.Source.RULES, summarise(template, mentioned, requirements.size()), null));
  }

  private static String summarise(
      Optional<GoalTemplate> template, Set<Skill> mentioned, int requirementCount) {
    if (requirementCount == 0) {
      return "No skills from the skill graph could be recognised in this goal. "
          + "Add the skills it needs yourself, or start from a template.";
    }
    String basis =
        template
            .map(matched -> "the \"%s\" template".formatted(matched.title()))
            .orElse("the skills your goal names");
    String extra =
        template.isPresent() && !mentioned.isEmpty() ? " and the skills your goal names" : "";
    return "Matched your goal to %s%s: %d skills to reach."
        .formatted(basis, extra, requirementCount);
  }
}
