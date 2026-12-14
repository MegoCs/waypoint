package io.github.megocs.waypoint.skill;

import static io.github.megocs.waypoint.skill.Proficiency.ADVANCED;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.EXPERT;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static io.github.megocs.waypoint.skill.Proficiency.NONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ProficiencyTest {

  @Test
  void levelsAreOrderedFromNoneToExpert() {
    assertThat(Proficiency.values())
        .containsExactly(NONE, BEGINNER, INTERMEDIATE, ADVANCED, EXPERT);
  }

  @Test
  void comparisonsTreatTheSameLevelAsReachedAndNotBelow() {
    assertThat(INTERMEDIATE.isAtLeast(INTERMEDIATE)).isTrue();
    assertThat(INTERMEDIATE.isBelow(INTERMEDIATE)).isFalse();
    assertThat(INTERMEDIATE.isAtLeast(ADVANCED)).isFalse();
    assertThat(INTERMEDIATE.isBelow(ADVANCED)).isTrue();
  }

  @Test
  void levelsUpToListsEveryLevelToClimbIncludingTheTarget() {
    assertThat(NONE.levelsUpTo(ADVANCED)).containsExactly(BEGINNER, INTERMEDIATE, ADVANCED);
    assertThat(INTERMEDIATE.levelsUpTo(EXPERT)).containsExactly(ADVANCED, EXPERT);
  }

  @ParameterizedTest
  @EnumSource(names = {"NONE", "BEGINNER", "INTERMEDIATE"})
  void nothingIsLeftToClimbAtOrAboveTheTarget(Proficiency target) {
    assertThat(INTERMEDIATE.levelsUpTo(target)).isEmpty();
  }

  @Test
  void previousStepsDownOneLevelUntilThereIsNone() {
    assertThat(EXPERT.previous()).isEqualTo(ADVANCED);
    assertThat(BEGINNER.previous()).isEqualTo(NONE);
    assertThatIllegalStateException().isThrownBy(NONE::previous);
  }

  @Test
  void higherOfAndLowerOfDoNotDependOnArgumentOrder() {
    assertThat(Proficiency.higherOf(BEGINNER, EXPERT)).isEqualTo(EXPERT);
    assertThat(Proficiency.higherOf(EXPERT, BEGINNER)).isEqualTo(EXPERT);
    assertThat(Proficiency.lowerOf(BEGINNER, EXPERT)).isEqualTo(BEGINNER);
    assertThat(Proficiency.lowerOf(EXPERT, BEGINNER)).isEqualTo(BEGINNER);
  }
}
