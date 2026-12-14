package io.github.megocs.waypoint.goal;

import static io.github.megocs.waypoint.skill.SkillGraphs.id;
import static java.util.stream.Collectors.toMap;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraphs;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuleBasedGoalInterpreterTest {

  private final RuleBasedGoalInterpreter interpreter =
      new RuleBasedGoalInterpreter(SkillGraphs.REAL, GoalCatalogs.REAL);

  @Test
  void combinesTheBestTemplateWithTheSkillsTheGoalNames() {
    GoalInterpretation interpretation =
        interpret(GoalKind.ROLE, "Backend engineer with Java, Spring and Redis");

    assertThat(levels(interpretation))
        .containsEntry(id("PostgreSQL"), Proficiency.INTERMEDIATE) // from the template
        .containsEntry(id("Redis"), Proficiency.INTERMEDIATE); // only in the text
    assertThat(interpretation.analysis().summary())
        .contains("Backend Engineer (Java)")
        .contains("the skills your goal names")
        .contains(interpretation.requirements().size() + " skills");
  }

  @Test
  void aNamedSkillKeepsTheTemplatesLevelButSaysItWasNamed() {
    GoalInterpretation interpretation = interpret(GoalKind.ROLE, "Backend engineer in Java");

    assertThat(interpretation.requirements())
        .filteredOn(requirement -> requirement.skillId() == id("Java"))
        .containsExactly(
            new Requirement(
                id("Java"), Proficiency.ADVANCED, RequirementOrigin.RULES, "Named in your goal"));
  }

  @Test
  void namedSkillsAloneAreEnoughWhenNoTemplateFits() {
    GoalInterpretation interpretation =
        interpret(GoalKind.PROJECT, "Cache sessions in Redis and draw charts in Grafana");

    assertThat(levels(interpretation))
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(id("Redis"), Proficiency.INTERMEDIATE, id("Grafana"), Proficiency.INTERMEDIATE));
    assertThat(interpretation.analysis().summary())
        .startsWith("Matched your goal to the skills your goal names: 2 skills");
  }

  @Test
  void anUnrecognisableGoalStillGetsAnAnswerThatSaysWhatToDo() {
    GoalInterpretation interpretation = interpret(GoalKind.PROJECT, "Restore a wooden boat");

    assertThat(interpretation.requirements()).isEmpty();
    assertThat(interpretation.analysis().summary())
        .contains("No skills")
        .contains("start from a template");
  }

  @Test
  void everythingIsMarkedAsTheWorkOfRules() {
    GoalInterpretation interpretation =
        interpret(GoalKind.STACK, "Android apps in Kotlin, plus GraphQL");

    assertThat(interpretation.analysis().source()).isEqualTo(GoalAnalysis.Source.RULES);
    assertThat(interpretation.analysis().notice()).isNull();
    assertThat(interpretation.requirements())
        .extracting(Requirement::origin)
        .containsOnly(RequirementOrigin.RULES);
  }

  private GoalInterpretation interpret(GoalKind kind, String title) {
    return interpreter.interpret(new Goal(kind, title, ""), Map.of());
  }

  private static Map<Integer, Proficiency> levels(GoalInterpretation interpretation) {
    return interpretation.requirements().stream()
        .collect(toMap(Requirement::skillId, Requirement::targetLevel));
  }
}
