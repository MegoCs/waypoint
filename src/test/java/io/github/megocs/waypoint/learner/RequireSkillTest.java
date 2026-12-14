package io.github.megocs.waypoint.learner;

import static io.github.megocs.waypoint.goal.RequirementOrigin.MANUAL;
import static io.github.megocs.waypoint.goal.RequirementOrigin.PREREQUISITE;
import static io.github.megocs.waypoint.goal.RequirementOrigin.TEMPLATE;
import static io.github.megocs.waypoint.skill.Proficiency.ADVANCED;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static io.github.megocs.waypoint.skill.SkillGraphs.id;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.TestcontainersConfiguration;
import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.GoalCatalogs;
import io.github.megocs.waypoint.goal.GoalInterpretation;
import io.github.megocs.waypoint.goal.GoalInterpreter;
import io.github.megocs.waypoint.goal.GoalKind;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.goal.RequirementOrigin;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraphs;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionOperations;

/** How a requirement the learner adds meets the ones their goal already has, down to storage. */
@JdbcTest
@Import({TestcontainersConfiguration.class, JdbcLearnerRepository.class})
class RequireSkillTest {

  @Autowired private LearnerRepository repository;
  @Autowired private TransactionOperations transaction;
  @Autowired private ApplicationEventPublisher events;

  private List<Requirement> derivedFromGoal = List.of();
  private LearnerService learners;
  private UUID learnerId;

  @BeforeEach
  void registerLearner() {
    GoalInterpreter interpreter =
        (goal, knownSkills) ->
            new GoalInterpretation(
                derivedFromGoal, new GoalAnalysis(GoalAnalysis.Source.RULES, "", null));
    learners =
        new LearnerService(
            repository,
            SkillGraphs.REAL,
            interpreter,
            GoalCatalogs.REAL,
            events,
            transaction,
            Clock.systemUTC());
    learnerId = learners.register("Ada", 6, List.of()).id();
  }

  @Test
  void aFoundationThatIsTooLowForTheNewSkillIsRaised() {
    goalRequires("TypeScript", INTERMEDIATE, TEMPLATE);
    assertThat(levelOf("JavaScript")).isEqualTo(BEGINNER);

    learners.requireSkill(learnerId, id("React.js"), ADVANCED);

    assertThat(requirement("JavaScript"))
        .isEqualTo(
            new Requirement(
                id("JavaScript"), INTERMEDIATE, PREREQUISITE, "Foundation for React.js"));
  }

  @Test
  void raisingASkillRaisesTheFoundationsItBroughtAlong() {
    goalRequires("Docker", BEGINNER, TEMPLATE);
    learners.requireSkill(learnerId, id("Spring Boot"), BEGINNER);
    assertThat(levelOf("Java")).isEqualTo(BEGINNER);

    learners.requireSkill(learnerId, id("Spring Boot"), ADVANCED);

    assertThat(levelOf("Java")).isEqualTo(INTERMEDIATE);
  }

  @Test
  void loweringASkillDoesNotLowerAFoundation() {
    goalRequires("Spring Boot", ADVANCED, TEMPLATE);

    learners.requireSkill(learnerId, id("Spring Boot"), BEGINNER);

    assertThat(levelOf("Java")).isEqualTo(INTERMEDIATE);
  }

  @Test
  void aLevelTheLearnerChoseThemselvesStays() {
    goalRequires("Docker", BEGINNER, TEMPLATE);
    learners.requireSkill(learnerId, id("Java"), BEGINNER);

    learners.requireSkill(learnerId, id("Spring Boot"), ADVANCED);

    assertThat(requirement("Java"))
        .isEqualTo(new Requirement(id("Java"), BEGINNER, MANUAL, "Added by you"));
  }

  @Test
  void aHigherLevelFromTheGoalStays() {
    goalRequires("Java", ADVANCED, TEMPLATE);

    learners.requireSkill(learnerId, id("Spring Boot"), ADVANCED);

    assertThat(requirement("Java").origin()).isEqualTo(TEMPLATE);
    assertThat(levelOf("Java")).isEqualTo(ADVANCED);
  }

  @Test
  void aFoundationTheLearnerRemovedDoesNotComeBackWithAnUnrelatedSkill() {
    goalRequires("Spring Boot", ADVANCED, TEMPLATE);
    learners.waiveSkill(learnerId, id("Java"));

    learners.requireSkill(learnerId, id("PostgreSQL"), INTERMEDIATE);

    assertThat(learners.get(learnerId).requirements())
        .extracting(Requirement::skillId)
        .containsExactlyInAnyOrder(id("Spring Boot"), id("PostgreSQL"), id("SQL"));
  }

  @Test
  void removingASkillRemovesTheFoundationsOnlyItNeeded() {
    goalRequires("Docker", BEGINNER, TEMPLATE);
    learners.requireSkill(learnerId, id("Spring Boot"), ADVANCED);
    assertThat(requirement("Java").origin()).isEqualTo(PREREQUISITE);

    Learner learner = learners.waiveSkill(learnerId, id("Spring Boot"));

    assertThat(learner.requirements())
        .extracting(Requirement::skillId)
        .containsExactly(id("Docker"));
    assertThat(learner.waivedSkills()).containsExactly(id("Spring Boot"));
  }

  @Test
  void aFoundationAnotherSkillStillNeedsStaysAtWhatThatSkillNeeds() {
    goalRequires("TypeScript", INTERMEDIATE, TEMPLATE);
    learners.requireSkill(learnerId, id("React.js"), ADVANCED);
    assertThat(levelOf("JavaScript")).isEqualTo(INTERMEDIATE);

    learners.waiveSkill(learnerId, id("React.js"));

    assertThat(requirement("JavaScript"))
        .isEqualTo(
            new Requirement(id("JavaScript"), BEGINNER, PREREQUISITE, "Foundation for TypeScript"));
  }

  @Test
  void removingASkillLeavesAFoundationTheGoalAsksForItself() {
    goalRequires("Java", ADVANCED, TEMPLATE);
    learners.requireSkill(learnerId, id("Spring Boot"), ADVANCED);

    learners.waiveSkill(learnerId, id("Spring Boot"));

    assertThat(requirement("Java").origin()).isEqualTo(TEMPLATE);
    assertThat(levelOf("Java")).isEqualTo(ADVANCED);
  }

  @Test
  void removingAFoundationLeavesTheSkillThatNeedsIt() {
    goalRequires("Spring Boot", ADVANCED, TEMPLATE);

    Learner learner = learners.waiveSkill(learnerId, id("Java"));

    assertThat(learner.requirements())
        .extracting(Requirement::skillId)
        .containsExactly(id("Spring Boot"));
  }

  @Test
  void settingTheSameGoalAgainDoesNotBringBackTheFoundationsOfARemovedSkill() {
    Goal goal = new Goal(GoalKind.STACK, "Something new", "");
    derivedFromGoal =
        List.of(
            new Requirement(id("Docker"), BEGINNER, TEMPLATE, null),
            new Requirement(id("Spring Boot"), ADVANCED, TEMPLATE, null));
    learners.setGoal(learnerId, goal);
    learners.waiveSkill(learnerId, id("Spring Boot"));

    Learner learner = learners.setGoal(learnerId, goal);

    assertThat(learner.requirements())
        .extracting(Requirement::skillId)
        .containsExactly(id("Docker"));
  }

  @Test
  void settingTheSameGoalAgainChangesNothingWhenItIsReadTheSameWay() {
    goalRequires("Spring Boot", ADVANCED, TEMPLATE);
    learners.requireSkill(learnerId, id("Spring Boot"), BEGINNER);
    learners.requireSkill(learnerId, id("React.js"), INTERMEDIATE);
    learners.waiveSkill(learnerId, id("JavaScript"));
    List<Requirement> before = List.copyOf(learners.get(learnerId).requirements());

    goalRequires("Spring Boot", ADVANCED, TEMPLATE);

    assertThat(learners.get(learnerId).requirements()).containsExactlyElementsOf(before);
  }

  @Test
  void aRemovedFoundationThatAnAddedSkillBroughtBackStaysWhenTheSameGoalIsSetAgain() {
    goalRequires("Docker", BEGINNER, TEMPLATE);
    learners.requireSkill(learnerId, id("Java"), BEGINNER);
    learners.waiveSkill(learnerId, id("Java"));
    learners.requireSkill(learnerId, id("Spring Boot"), ADVANCED);

    goalRequires("Docker", BEGINNER, TEMPLATE);

    assertThat(requirement("Java"))
        .isEqualTo(
            new Requirement(id("Java"), INTERMEDIATE, PREREQUISITE, "Foundation for Spring Boot"));
  }

  private void goalRequires(String skill, Proficiency level, RequirementOrigin origin) {
    derivedFromGoal = List.of(new Requirement(id(skill), level, origin, null));
    learners.setGoal(learnerId, new Goal(GoalKind.STACK, "Something new", ""));
  }

  private Requirement requirement(String skill) {
    return learners.get(learnerId).requirementFor(id(skill)).orElseThrow();
  }

  private Proficiency levelOf(String skill) {
    return requirement(skill).targetLevel();
  }
}
