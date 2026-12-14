package io.github.megocs.waypoint.goal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class GoalTest {

  @Test
  void surroundingWhitespaceIsDroppedBeforeTheLengthIsChecked() {
    var goal = new Goal(GoalKind.ROLE, "  " + "x".repeat(Goal.MAX_TITLE_LENGTH) + "\n", "  why ");

    assertThat(goal.title()).hasSize(Goal.MAX_TITLE_LENGTH);
    assertThat(goal.description()).isEqualTo("why");
  }

  @Test
  void rejectsATitleThatIsBlankOrTooLong() {
    assertThatIllegalArgumentException().isThrownBy(() -> goal(" \t ", ""));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> goal("x".repeat(Goal.MAX_TITLE_LENGTH + 1), ""));
  }

  @Test
  void rejectsADescriptionThatIsTooLong() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> goal("Title", "x".repeat(Goal.MAX_DESCRIPTION_LENGTH + 1)));
  }

  @Test
  void titleAndDescriptionStaySeparateWordsInTheText() {
    assertThat(goal("Learn Java", "Spring too").text()).isEqualTo("Learn Java\nSpring too");
    assertThat(goal("Learn Java", "").text()).isEqualTo("Learn Java");
  }

  private static Goal goal(String title, String description) {
    return new Goal(GoalKind.STACK, title, description);
  }
}
