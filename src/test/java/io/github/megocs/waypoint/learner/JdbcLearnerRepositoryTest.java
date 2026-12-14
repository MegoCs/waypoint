package io.github.megocs.waypoint.learner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.tuple;

import io.github.megocs.waypoint.TestcontainersConfiguration;
import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.GoalKind;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.goal.RequirementOrigin;
import io.github.megocs.waypoint.skill.Proficiency;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@JdbcTest
@Import({TestcontainersConfiguration.class, JdbcLearnerRepository.class})
class JdbcLearnerRepositoryTest {

  private static final Instant REGISTERED_AT = Instant.parse("2026-12-14T08:30:00.123456Z");
  private static final int JAVA = 56;
  private static final int CSHARP = 91;
  private static final int DOCKER = 13;

  @Autowired private LearnerRepository learners;
  @Autowired private JdbcClient jdbc;

  @Test
  void aCompleteProfileSurvivesStorage() {
    Learner ada = register("Ada");
    ada.rate(new LearnerSkill(CSHARP, Proficiency.ADVANCED, new BigDecimal("6.5")));
    ada.rate(new LearnerSkill(DOCKER, Proficiency.BEGINNER, BigDecimal.ZERO));
    ada.pursue(
        new Goal(GoalKind.ROLE, "Backend Engineer (Java)", "On the JVM, with \"real\" users"),
        new GoalAnalysis(GoalAnalysis.Source.RULES, "Two skills to reach.", "Claude was away."),
        List.of(
            new Requirement(JAVA, Proficiency.EXPERT, RequirementOrigin.AGENT, "The core"),
            new Requirement(DOCKER, Proficiency.INTERMEDIATE, RequirementOrigin.MANUAL, null),
            new Requirement(CSHARP, Proficiency.BEGINNER, RequirementOrigin.AGENT, null)));
    ada.waive(CSHARP);

    learners.insert(ada);

    assertThat(learners.findById(ada.id()))
        .get()
        .usingRecursiveComparison()
        .withStrictTypeChecking()
        .isEqualTo(ada);
  }

  @Test
  void aLearnerWithoutAGoalHasNoneAfterLoading() {
    Learner ada = register("Ada");

    learners.insert(ada);

    Learner loaded = load(ada);
    assertThat(loaded.goal()).isEmpty();
    assertThat(loaded.goalAnalysis()).isEmpty();
    assertThat(loaded.skills()).isEmpty();
    assertThat(loaded.requirements()).isEmpty();
    assertThat(loaded.waivedSkills()).isEmpty();
  }

  @Test
  void anUnknownLearnerIsAbsent() {
    assertThat(learners.findById(UUID.randomUUID())).isEmpty();
  }

  @Test
  void updateReplacesTheWholeProfileAndMovesTheVersionOn() {
    UUID id = storedWithGoal("Ada").id();
    Learner ada = learners.findById(id).orElseThrow();
    ada.rename("Ada L.");
    ada.commitWeeklyHours(12);
    ada.forget(CSHARP);
    ada.rate(new LearnerSkill(JAVA, Proficiency.BEGINNER, BigDecimal.ONE));
    ada.waive(JAVA);
    ada.require(
        new Requirement(DOCKER, Proficiency.ADVANCED, RequirementOrigin.MANUAL, "Added by you"));

    learners.update(ada);

    Learner loaded = load(ada);
    assertThat(loaded.version()).isEqualTo(ada.version() + 1);
    assertThat(loaded).usingRecursiveComparison().ignoringFields("version").isEqualTo(ada);
    assertThat(loaded.waivedSkills()).containsExactly(JAVA);
  }

  @Test
  void aWaiverThatEndedIsGoneFromStorage() {
    Learner ada = storedWithGoal("Ada");
    ada = load(ada);
    ada.waive(JAVA);
    learners.update(ada);
    ada = load(ada);
    ada.require(new Requirement(JAVA, Proficiency.BEGINNER, RequirementOrigin.MANUAL, null));

    learners.update(ada);

    assertThat(load(ada).waivedSkills()).isEmpty();
    assertThat(rowsOf("waived_skill", ada)).isZero();
  }

  @Test
  void aStaleCopyCannotOverwriteANewerOne() {
    Learner stored = storedWithGoal("Ada");
    Learner mine = load(stored);
    Learner theirs = load(stored);
    theirs.rename("Theirs");
    learners.update(theirs);

    mine.rename("Mine");
    mine.forget(CSHARP);

    assertThatExceptionOfType(StaleLearnerException.class).isThrownBy(() -> learners.update(mine));
    assertThat(load(stored).displayName()).isEqualTo("Theirs");
    assertThat(load(stored).statedLevel(CSHARP)).isEqualTo(Proficiency.ADVANCED);
  }

  @Test
  void deletingALearnerDeletesWhatBelongsToThemAndNothingElse() {
    Learner ada = storedWithGoal("Ada");
    Learner grace = storedWithGoal("Grace");
    for (Learner stored : List.of(ada, grace)) {
      Learner learner = load(stored);
      learner.require(
          new Requirement(DOCKER, Proficiency.BEGINNER, RequirementOrigin.MANUAL, null));
      learner.waive(DOCKER);
      learners.update(learner);
    }

    assertThat(learners.deleteById(ada.id())).isTrue();
    assertThat(learners.deleteById(ada.id())).isFalse();

    assertThat(learners.findById(ada.id())).isEmpty();
    assertThat(rowsOf("learner_skill", ada)).isZero();
    assertThat(rowsOf("goal_requirement", ada)).isZero();
    assertThat(rowsOf("waived_skill", ada)).isZero();
    assertThat(rowsOf("learner_skill", grace)).isEqualTo(1);
    assertThat(rowsOf("goal_requirement", grace)).isEqualTo(1);
    assertThat(rowsOf("waived_skill", grace)).isEqualTo(1);
  }

  @Test
  void summariesAreOrderedByNameWhateverTheCase() {
    learners.insert(register("grace"));
    storedWithGoal("Linus");
    learners.insert(register("Ada"));

    assertThat(learners.findAllSummaries())
        .extracting(
            LearnerRepository.Summary::displayName,
            LearnerRepository.Summary::goalTitle,
            LearnerRepository.Summary::createdAt)
        .containsExactly(
            tuple("Ada", null, REGISTERED_AT),
            tuple("grace", null, REGISTERED_AT),
            tuple("Linus", "Learn Java", REGISTERED_AT));
  }

  private static Learner register(String name) {
    return Learner.register(UUID.randomUUID(), name, 6, REGISTERED_AT);
  }

  private Learner storedWithGoal(String name) {
    Learner learner = register(name);
    learner.rate(new LearnerSkill(CSHARP, Proficiency.ADVANCED, BigDecimal.TEN));
    learner.pursue(
        new Goal(GoalKind.STACK, "Learn Java", ""),
        new GoalAnalysis(GoalAnalysis.Source.TEMPLATE, "One skill", null),
        List.of(new Requirement(JAVA, Proficiency.ADVANCED, RequirementOrigin.TEMPLATE, null)));
    learners.insert(learner);
    return learner;
  }

  private Learner load(Learner learner) {
    return learners.findById(learner.id()).orElseThrow();
  }

  private int rowsOf(String childTable, Learner learner) {
    return jdbc.sql("select count(*) from " + childTable + " where learner_id = :id")
        .param("id", learner.id())
        .query(Integer.class)
        .single();
  }
}
