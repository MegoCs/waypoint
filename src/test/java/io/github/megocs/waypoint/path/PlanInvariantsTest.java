package io.github.megocs.waypoint.path;

import static io.github.megocs.waypoint.learner.LearnerFixture.learner;
import static io.github.megocs.waypoint.skill.Proficiency.ADVANCED;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static java.util.stream.Collectors.toMap;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.gap.SkillLevels;
import io.github.megocs.waypoint.goal.GoalCatalogs;
import io.github.megocs.waypoint.goal.Prerequisites;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.learner.Learner;
import io.github.megocs.waypoint.learner.LearnerFixture;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraph;
import io.github.megocs.waypoint.skill.SkillGraphs;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** What must hold for any plan, checked for every goal template and a range of learners. */
class PlanInvariantsTest {

  /** Learners who meet the templates from different directions. */
  private enum Profile {
    NEWCOMER(learner -> learner),
    DOTNET_DEVELOPER(learner ->
        learner
            .knows("C#", ADVANCED)
            .knows("MSSQL", INTERMEDIATE)
            .knows("Azure", BEGINNER)
            .knows("Git", ADVANCED)),
    FRONTEND_DEVELOPER(learner ->
        learner
            .knows("Angular", ADVANCED)
            .knows("CSS", INTERMEDIATE)
            .knows("HTML", INTERMEDIATE)
            .knows("Node.js", BEGINNER)),
    /** Strong in what is built on top, weaker in the foundation they listed. */
    SELF_TAUGHT(learner ->
        learner
            .knows("Java", BEGINNER)
            .knows("Spring Boot", ADVANCED)
            .knows("PostgreSQL", BEGINNER)
            .knows("Pandas", INTERMEDIATE));

    private final UnaryOperator<LearnerFixture> skills;

    Profile(UnaryOperator<LearnerFixture> skills) {
      this.skills = skills;
    }

    Learner aimingFor(String templateId) {
      var template = GoalCatalogs.REAL.find(templateId).orElseThrow();
      return skills.apply(learner()).aimsFor(template).build();
    }
  }

  private final SkillGraph graph = SkillGraphs.REAL;

  static Stream<Arguments> everyTemplateForEveryProfile() {
    return GoalCatalogs.REAL.all().stream()
        .flatMap(template ->
            Arrays.stream(Profile.values()).map(profile -> Arguments.of(profile, template.id())));
  }

  /** Walks the plan as the learner would and checks that each step is possible when it comes up. */
  @ParameterizedTest
  @MethodSource("everyTemplateForEveryProfile")
  void everyStepIsWithinReachWhenItsTurnComes(Profile profile, String templateId) {
    Learner learner = profile.aimingFor(templateId);
    Map<Integer, Proficiency> reached = effectiveLevelsOf(learner);

    for (StepDraft step : PathPlanners.REAL.plan(learner)) {
      Skill skill = step.skill();
      assertThat(reached.get(skill.id()))
          .as("level of %s before its step to %s", skill.name(), step.toLevel())
          .isEqualTo(step.toLevel().previous());
      graph
          .parentOf(skill.id())
          .ifPresent(parent ->
              assertThat(reached.get(parent.id()))
                  .as("level of %s before %s %s", parent.name(), skill.name(), step.toLevel())
                  .isGreaterThanOrEqualTo(Prerequisites.levelFor(step.toLevel())));
      reached.put(skill.id(), step.toLevel());
    }

    assertThat(learner.requirements())
        .allSatisfy(requirement ->
            assertThat(reached.get(requirement.skillId()))
                .isGreaterThanOrEqualTo(requirement.targetLevel()));
  }

  @ParameterizedTest
  @MethodSource("everyTemplateForEveryProfile")
  void nothingIsPlannedTwiceOrBeyondWhatTheGoalRequires(Profile profile, String templateId) {
    Learner learner = profile.aimingFor(templateId);
    Map<Integer, Proficiency> targets =
        learner.requirements().stream()
            .collect(toMap(Requirement::skillId, Requirement::targetLevel));

    List<StepDraft> plan = PathPlanners.REAL.plan(learner);

    assertThat(plan).extracting(StepDraft::key).doesNotHaveDuplicates();
    assertThat(plan)
        .allSatisfy(
            step -> assertThat(step.toLevel()).isLessThanOrEqualTo(targets.get(step.skill().id())));
  }

  @ParameterizedTest
  @MethodSource("everyTemplateForEveryProfile")
  void theSameProfileAndGoalAlwaysGiveTheSamePlan(Profile profile, String templateId) {
    assertThat(PathPlanners.REAL.plan(profile.aimingFor(templateId)))
        .isEqualTo(PathPlanners.REAL.plan(profile.aimingFor(templateId)));
  }

  /** The service replans after every finished step; that must not reshuffle what is left. */
  @ParameterizedTest
  @MethodSource("everyTemplateForEveryProfile")
  void followingThePlanNeverChangesTheRestOfIt(Profile profile, String templateId) {
    Learner learner = profile.aimingFor(templateId);
    List<StepKey> remaining = keysOf(PathPlanners.REAL.plan(learner));

    while (!remaining.isEmpty()) {
      StepKey finished = remaining.getFirst();
      remaining = remaining.subList(1, remaining.size());
      learner.reach(finished.skillId(), finished.toLevel());

      assertThat(keysOf(PathPlanners.REAL.plan(learner)))
          .as("what is left after %s", finished.asText())
          .isEqualTo(remaining);
    }
  }

  private static List<StepKey> keysOf(List<StepDraft> plan) {
    return plan.stream().map(StepDraft::key).toList();
  }

  private Map<Integer, Proficiency> effectiveLevelsOf(Learner learner) {
    SkillLevels known = SkillLevels.of(learner.statedLevels(), graph);
    var levels = new HashMap<Integer, Proficiency>();
    graph.all().forEach(skill -> levels.put(skill.id(), known.levelOf(skill.id())));
    return levels;
  }
}
