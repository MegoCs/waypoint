package io.github.megocs.waypoint.learner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.github.megocs.waypoint.skill.Proficiency;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class LearnerSkillTest {

  @Test
  void aSkillInAProfileIsAtLeastBeginner() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new LearnerSkill(1, Proficiency.NONE, BigDecimal.ONE));
  }

  @ParameterizedTest
  @CsvSource({"3, 3.0", "2.25, 2.3", "0, 0.0", "60, 60.0"})
  void yearsAreKeptToOneDecimalSoEqualExperienceComparesEqual(String given, String kept) {
    assertThat(yearsOf(given).yearsOfExperience()).isEqualTo(new BigDecimal(kept));
  }

  @ParameterizedTest
  @ValueSource(strings = {"-1", "60.1", "1000"})
  void yearsOutsideTheRangeAreRejected(String years) {
    assertThatIllegalArgumentException().isThrownBy(() -> yearsOf(years));
  }

  private static LearnerSkill yearsOf(String years) {
    return new LearnerSkill(1, Proficiency.BEGINNER, new BigDecimal(years));
  }
}
