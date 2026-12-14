package io.github.megocs.waypoint.learner;

import static io.github.megocs.waypoint.skill.Proficiency.ADVANCED;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static io.github.megocs.waypoint.skill.Proficiency.NONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.GoalKind;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.goal.RequirementOrigin;
import io.github.megocs.waypoint.skill.Proficiency;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LearnerTest {

  private static final int JAVA = 56;
  private static final int DOCKER = 13;
  private static final int GIT = 233;

  private static final Goal GOAL = new Goal(GoalKind.ROLE, "Backend engineer", "");
  private static final GoalAnalysis ANALYSIS =
      new GoalAnalysis(GoalAnalysis.Source.RULES, "Two skills", null);

  private final Learner learner =
      Learner.register(UUID.randomUUID(), " Ada ", 6, LearnerFixture.REGISTERED_AT);

  @Test
  void startsWithATrimmedNameAndAnEmptyProfile() {
    assertThat(learner.displayName()).isEqualTo("Ada");
    assertThat(learner.skills()).isEmpty();
    assertThat(learner.goal()).isEmpty();
    assertThat(learner.requirements()).isEmpty();
  }

  @Test
  void anInvalidNameIsRejectedAndTheOldOneKept() {
    assertThatIllegalArgumentException().isThrownBy(() -> learner.rename("   "));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> learner.rename("x".repeat(Learner.MAX_NAME_LENGTH + 1)));
    assertThat(learner.displayName()).isEqualTo("Ada");
  }

  @ParameterizedTest
  @ValueSource(ints = {-1, 0, 81})
  void weeklyHoursOutsideTheRangeAreRejectedAndTheOldOnesKept(int hours) {
    assertThatIllegalArgumentException().isThrownBy(() -> learner.commitWeeklyHours(hours));
    assertThat(learner.weeklyHours()).isEqualTo(6);
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 80})
  void weeklyHoursMayBeAtEitherEndOfTheRange(int hours) {
    learner.commitWeeklyHours(hours);

    assertThat(learner.weeklyHours()).isEqualTo(hours);
  }

  @Test
  void ratingASkillAgainReplacesTheEarlierRatingEvenWithALowerOne() {
    learner.rate(skill(JAVA, ADVANCED, "5"));
    learner.rate(skill(JAVA, BEGINNER, "1"));

    assertThat(learner.skills()).containsExactly(skill(JAVA, BEGINNER, "1"));
  }

  @Test
  void aSkillThatWasNeverStatedHasLevelNone() {
    assertThat(learner.statedLevel(JAVA)).isEqualTo(NONE);
    assertThat(learner.statedLevels()).isEmpty();
  }

  @Test
  void reachingALevelRaisesTheSkillAndKeepsTheRecordedExperience() {
    learner.rate(skill(JAVA, BEGINNER, "2.5"));

    learner.reach(JAVA, INTERMEDIATE);

    assertThat(learner.skills()).containsExactly(skill(JAVA, INTERMEDIATE, "2.5"));
  }

  @Test
  void reachingALevelNeverLowersASkill() {
    learner.rate(skill(JAVA, ADVANCED, "5"));

    learner.reach(JAVA, INTERMEDIATE);

    assertThat(learner.statedLevel(JAVA)).isEqualTo(ADVANCED);
  }

  @Test
  void reachingALevelInANewSkillAddsItWithoutExperience() {
    learner.reach(DOCKER, BEGINNER);

    assertThat(learner.skills()).containsExactly(skill(DOCKER, BEGINNER, "0"));
  }

  @Test
  void forgettingASkillTellsWhetherItWasThere() {
    learner.rate(skill(JAVA, BEGINNER, "1"));

    assertThat(learner.forget(JAVA)).isTrue();
    assertThat(learner.forget(JAVA)).isFalse();
    assertThat(learner.statedLevel(JAVA)).isEqualTo(NONE);
  }

  @Test
  void aNewGoalReplacesEverythingTheOldOneRequired() {
    learner.pursue(GOAL, ANALYSIS, List.of(requirement(JAVA, ADVANCED)));
    learner.require(requirement(DOCKER, BEGINNER));
    var nextGoal = new Goal(GoalKind.STACK, "Containers", "");
    var nextAnalysis = new GoalAnalysis(GoalAnalysis.Source.AGENT, "One skill", null);

    learner.pursue(nextGoal, nextAnalysis, List.of(requirement(DOCKER, INTERMEDIATE)));

    assertThat(learner.goal()).contains(nextGoal);
    assertThat(learner.goalAnalysis()).contains(nextAnalysis);
    assertThat(learner.requirements()).containsExactly(requirement(DOCKER, INTERMEDIATE));
  }

  @Test
  void theSameGoalAgainKeepsManualRequirementsOverDerivedOnes() {
    learner.pursue(GOAL, ANALYSIS, List.of(derived(JAVA, ADVANCED), derived(GIT, BEGINNER)));
    learner.require(requirement(JAVA, BEGINNER));
    learner.require(requirement(DOCKER, INTERMEDIATE));

    learner.pursue(GOAL, ANALYSIS, List.of(derived(JAVA, INTERMEDIATE)));

    assertThat(learner.requirements())
        .containsExactlyInAnyOrder(requirement(JAVA, BEGINNER), requirement(DOCKER, INTERMEDIATE));
  }

  @Test
  void theSameGoalAgainDoesNotBringWaivedSkillsBack() {
    learner.pursue(GOAL, ANALYSIS, List.of(derived(JAVA, ADVANCED), derived(GIT, BEGINNER)));
    learner.waive(JAVA);

    learner.pursue(GOAL, ANALYSIS, List.of(derived(JAVA, ADVANCED), derived(GIT, BEGINNER)));
    learner.pursue(GOAL, ANALYSIS, List.of(derived(JAVA, ADVANCED), derived(DOCKER, BEGINNER)));

    assertThat(learner.requirements()).containsExactly(derived(DOCKER, BEGINNER));
  }

  @Test
  void aDifferentGoalForgetsWhatWasWaivedForGood() {
    learner.pursue(GOAL, ANALYSIS, List.of(derived(JAVA, ADVANCED)));
    learner.waive(JAVA);

    learner.pursue(
        new Goal(GoalKind.STACK, "The JVM", ""), ANALYSIS, List.of(derived(JAVA, BEGINNER)));
    assertThat(learner.requirements()).containsExactly(derived(JAVA, BEGINNER));

    learner.pursue(GOAL, ANALYSIS, List.of(derived(JAVA, ADVANCED)));
    assertThat(learner.requirements()).containsExactly(derived(JAVA, ADVANCED));
  }

  @Test
  void requiringAWaivedSkillAgainEndsTheWaiver() {
    learner.pursue(GOAL, ANALYSIS, List.of(derived(JAVA, ADVANCED), derived(GIT, BEGINNER)));
    learner.waive(JAVA);
    learner.waive(GIT);

    learner.require(requirement(JAVA, BEGINNER));
    learner.requireFoundations(List.of(derived(GIT, BEGINNER)));

    assertThat(learner.waivedSkills()).isEmpty();
  }

  @Test
  void aFoundationThatNothingNeedsAnyMoreGoesWithoutBeingWaived() {
    learner.pursue(GOAL, ANALYSIS, List.of(derived(DOCKER, BEGINNER), foundation(JAVA, BEGINNER)));

    learner.settleFoundations(List.of(JAVA), List.of());

    assertThat(learner.requirements()).containsExactly(derived(DOCKER, BEGINNER));
    assertThat(learner.waivedSkills()).isEmpty();
  }

  @Test
  void aFoundationThatIsStillNeededTakesTheLevelItNeedsNow() {
    learner.pursue(GOAL, ANALYSIS, List.of(foundation(JAVA, INTERMEDIATE)));

    learner.settleFoundations(List.of(JAVA), List.of(foundation(JAVA, BEGINNER)));

    assertThat(learner.requirements()).containsExactly(foundation(JAVA, BEGINNER));
  }

  @Test
  void settlingFoundationsLeavesWhatWasAskedForAlone() {
    learner.pursue(GOAL, ANALYSIS, List.of(derived(JAVA, ADVANCED), foundation(GIT, INTERMEDIATE)));

    learner.settleFoundations(List.of(JAVA), List.of(foundation(JAVA, BEGINNER)));

    assertThat(learner.requirements())
        .containsExactly(derived(JAVA, ADVANCED), foundation(GIT, INTERMEDIATE));
    assertThat(learner.statedRequirements()).containsExactly(derived(JAVA, ADVANCED));
  }

  @Test
  void onlyARequirementCanBeWaived() {
    learner.pursue(GOAL, ANALYSIS, List.of());

    learner.waive(JAVA);

    assertThat(learner.waivedSkills()).isEmpty();
  }

  @Test
  void requirementsNeedAGoalToBelongTo() {
    assertThatIllegalStateException()
        .isThrownBy(() -> learner.require(requirement(JAVA, BEGINNER)));
    assertThatIllegalStateException()
        .isThrownBy(() -> learner.requireFoundations(List.of(requirement(JAVA, BEGINNER))));
    assertThat(learner.requirements()).isEmpty();
  }

  @Test
  void requiringASkillAgainReplacesItsRequirement() {
    learner.pursue(GOAL, ANALYSIS, List.of(requirement(JAVA, ADVANCED)));

    learner.require(requirement(JAVA, BEGINNER));

    assertThat(learner.requirements()).containsExactly(requirement(JAVA, BEGINNER));
  }

  @Test
  void foundationsLeaveWhatTheLearnerAskedForAlone() {
    learner.pursue(GOAL, ANALYSIS, List.of(requirement(JAVA, BEGINNER)));

    learner.requireFoundations(
        List.of(requirement(JAVA, ADVANCED), requirement(DOCKER, INTERMEDIATE)));

    assertThat(learner.requirements())
        .containsExactlyInAnyOrder(requirement(JAVA, BEGINNER), requirement(DOCKER, INTERMEDIATE));
  }

  @Test
  void aFoundationThatIsTooLowIsRaised() {
    var weak = new Requirement(JAVA, BEGINNER, RequirementOrigin.PREREQUISITE, "For Spring Boot");
    var strong = new Requirement(JAVA, INTERMEDIATE, RequirementOrigin.PREREQUISITE, "For more");
    learner.pursue(GOAL, ANALYSIS, List.of(weak));

    learner.requireFoundations(List.of(strong));
    learner.requireFoundations(List.of(weak));

    assertThat(learner.requirements()).containsExactly(strong);
  }

  @Test
  void waivingARequirementTellsWhetherThereWasOne() {
    learner.pursue(GOAL, ANALYSIS, List.of(requirement(JAVA, BEGINNER)));

    assertThat(learner.waive(JAVA)).isTrue();
    assertThat(learner.waive(JAVA)).isFalse();
    assertThat(learner.requirementFor(JAVA)).isEmpty();
  }

  @Test
  void collectionsCannotBeChangedBehindTheLearnersBack() {
    learner.pursue(GOAL, ANALYSIS, List.of(requirement(JAVA, BEGINNER)));
    learner.rate(skill(JAVA, BEGINNER, "1"));

    assertThatExceptionOfType(UnsupportedOperationException.class)
        .isThrownBy(() -> learner.requirements().clear());
    assertThatExceptionOfType(UnsupportedOperationException.class)
        .isThrownBy(() -> learner.skills().clear());
  }

  private static LearnerSkill skill(int id, Proficiency level, String years) {
    return new LearnerSkill(id, level, new BigDecimal(years));
  }

  private static Requirement derived(int skillId, Proficiency level) {
    return new Requirement(skillId, level, RequirementOrigin.AGENT, "Chosen by the AI");
  }

  private static Requirement foundation(int skillId, Proficiency level) {
    return new Requirement(skillId, level, RequirementOrigin.PREREQUISITE, "Foundation");
  }

  private static Requirement requirement(int skillId, Proficiency level) {
    return new Requirement(skillId, level, RequirementOrigin.MANUAL, null);
  }
}
