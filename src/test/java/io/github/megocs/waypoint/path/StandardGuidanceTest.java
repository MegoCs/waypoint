package io.github.megocs.waypoint.path;

import static io.github.megocs.waypoint.skill.SkillGraphs.skill;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.github.megocs.waypoint.gap.Effort;
import io.github.megocs.waypoint.skill.Proficiency;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;

class StandardGuidanceTest {

  private static final Effort EFFORT = Effort.of(30, null);

  private final StandardGuidance standard = new StandardGuidance();

  @ParameterizedTest
  @EnumSource(mode = Mode.EXCLUDE, names = "NONE")
  void everyLevelHasCompleteGuidanceThatNamesTheSkill(Proficiency level) {
    StepGuidance guidance = standard.forStep(skill("C#"), level, EFFORT);

    assertThat(guidance.isStandard()).isTrue();
    assertThat(guidance.focus()).hasSize(3).allSatisfy(focus -> assertThat(focus).contains("C#"));
    assertThat(guidance.practice()).contains("C#");
    assertThat(guidance.doneWhen()).contains("C#");
    assertThat(guidance.transferNote()).isNull();
  }

  @Test
  void eachLevelHasItsOwnFinishLine() {
    assertThat(Proficiency.NONE.levelsUpTo(Proficiency.EXPERT))
        .extracting(level -> standard.forStep(skill("Java"), level, EFFORT).doneWhen())
        .hasSize(4)
        .doesNotHaveDuplicates();
  }

  @Test
  void whatTheLearnerAlreadyKnowsIsPassedOn() {
    Effort shortened = Effort.of(30, new Effort.Transfer(List.of(5), 15, "You already know MySQL"));

    StepGuidance guidance =
        standard.forStep(skill("PostgreSQL"), Proficiency.INTERMEDIATE, shortened);

    assertThat(guidance.transferNote()).isEqualTo("You already know MySQL");
  }

  @Test
  void thereIsNoStepTowardsNone() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> standard.forStep(skill("Java"), Proficiency.NONE, EFFORT));
  }
}
