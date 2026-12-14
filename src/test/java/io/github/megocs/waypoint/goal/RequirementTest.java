package io.github.megocs.waypoint.goal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.github.megocs.waypoint.skill.Proficiency;
import org.junit.jupiter.api.Test;

class RequirementTest {

  @Test
  void cannotAskForNothing() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Requirement(1, Proficiency.NONE, RequirementOrigin.MANUAL, null));
  }

  @Test
  void aBlankRationaleCountsAsNone() {
    assertThat(because("  \n ").rationale()).isNull();
    assertThat(because(" It is the core of the job. ").rationale())
        .isEqualTo("It is the core of the job.");
  }

  @Test
  void anOverlongRationaleIsCutToTheLimitAndMarkedAsCut() {
    String fits = "x".repeat(Requirement.MAX_RATIONALE_LENGTH);

    assertThat(because(fits).rationale()).isEqualTo(fits);
    assertThat(because(fits + "y").rationale())
        .hasSize(Requirement.MAX_RATIONALE_LENGTH)
        .endsWith("x…");
  }

  private static Requirement because(String rationale) {
    return new Requirement(1, Proficiency.BEGINNER, RequirementOrigin.AGENT, rationale);
  }
}
