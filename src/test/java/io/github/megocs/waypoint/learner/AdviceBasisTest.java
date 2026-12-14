package io.github.megocs.waypoint.learner;

import static io.github.megocs.waypoint.skill.Proficiency.ADVANCED;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.GoalKind;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.goal.RequirementOrigin;
import io.github.megocs.waypoint.skill.Proficiency;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AdviceBasisTest {

  private static final int JAVA = 56;
  private static final int CSHARP = 91;

  private final Learner learner =
      Learner.register(UUID.randomUUID(), "Ada", 6, LearnerFixture.REGISTERED_AT);
  private AdviceBasis basis;

  @BeforeEach
  void adviseAnIntermediateCsharpDeveloper() {
    pursue("Backend engineer");
    rate(CSHARP, INTERMEDIATE);
    basis = AdviceBasis.of(learner);
  }

  @Test
  void holdsWhileTheLearnerOnlyLearnsMore() {
    rate(CSHARP, ADVANCED);
    rate(JAVA, BEGINNER);
    learner.reach(JAVA, INTERMEDIATE);

    assertThat(basis.stillHoldsFor(learner)).isTrue();
  }

  @Test
  void holdsWhenTheSameGoalIsSetAgainOrItsRequirementsChange() {
    pursue("Backend engineer");
    learner.require(new Requirement(JAVA, BEGINNER, RequirementOrigin.MANUAL, null));
    learner.waive(JAVA);

    assertThat(basis.stillHoldsFor(learner)).isTrue();
  }

  @Test
  void isLostWithADifferentGoal() {
    pursue("Data engineer");

    assertThat(basis.stillHoldsFor(learner)).isFalse();
  }

  @Test
  void isLostWhenASkillIsLowered() {
    rate(CSHARP, BEGINNER);

    assertThat(basis.stillHoldsFor(learner)).isFalse();
  }

  @Test
  void isLostWhenASkillIsRemoved() {
    learner.forget(CSHARP);

    assertThat(basis.stillHoldsFor(learner)).isFalse();
  }

  private void pursue(String title) {
    learner.pursue(
        new Goal(GoalKind.ROLE, title, ""),
        new GoalAnalysis(GoalAnalysis.Source.RULES, "", null),
        List.of());
  }

  private void rate(int skillId, Proficiency level) {
    learner.rate(new LearnerSkill(skillId, level, BigDecimal.ONE));
  }
}
