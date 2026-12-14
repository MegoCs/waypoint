package io.github.megocs.waypoint.gap;

import static io.github.megocs.waypoint.skill.Proficiency.ADVANCED;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.EXPERT;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static io.github.megocs.waypoint.skill.Proficiency.NONE;
import static io.github.megocs.waypoint.skill.SkillGraphs.id;
import static io.github.megocs.waypoint.skill.SkillGraphs.skill;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraphs;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class EffortEstimatorTest {

  private static final SkillLevels NOTHING = knowing(Map.of());

  private final EffortEstimator estimator = new EffortEstimator(SkillGraphs.REAL);

  @ParameterizedTest
  @CsvSource({"BEGINNER, 10, 15", "INTERMEDIATE, 30, 45", "ADVANCED, 60, 90", "EXPERT, 120, 180"})
  void higherLevelsTakeLongerAndFoundationsHalfAsLongAgain(
      Proficiency level, int leafHours, int foundationHours) {
    assertThat(estimator.baseHours(skill("Docker"), level)).isEqualTo(leafHours);
    assertThat(estimator.baseHours(skill("Java"), level)).isEqualTo(foundationHours);
  }

  @Test
  void thereIsNoEffortTowardsNone() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> estimator.baseHours(skill("Docker"), NONE));
  }

  @Test
  void withoutRelatedKnowledgeTheEstimateIsTheBase() {
    Effort effort = estimator.estimate(skill("PostgreSQL"), BEGINNER, NOTHING);

    assertThat(effort).isEqualTo(new Effort(10, 10, null));
  }

  @ParameterizedTest
  @CsvSource({"BEGINNER, 10, 7, 30", "INTERMEDIATE, 30, 26, 15"})
  void aKnownSiblingShortensTheEarlyLevels(
      Proficiency level, int baseHours, int estimatedHours, int reductionPercent) {
    SkillLevels mysql = knowing(Map.of(id("MySQL"), INTERMEDIATE));

    Effort effort = estimator.estimate(skill("PostgreSQL"), level, mysql);

    assertThat(effort.baseHours()).isEqualTo(baseHours);
    assertThat(effort.estimatedHours()).isEqualTo(estimatedHours);
    assertThat(effort.transfer())
        .isNotNull()
        .satisfies(transfer -> {
          assertThat(transfer.reductionPercent()).isEqualTo(reductionPercent);
          assertThat(transfer.fromSkillIds()).containsExactly(id("MySQL"));
          assertThat(transfer.note()).contains("MySQL", "SQL foundations", "PostgreSQL");
        });
  }

  @Test
  void aKnownSiblingDoesNotHelpPastIntermediate() {
    SkillLevels mysql = knowing(Map.of(id("MySQL"), EXPERT));

    assertThat(estimator.estimate(skill("PostgreSQL"), ADVANCED, mysql).transfer()).isNull();
    assertThat(estimator.estimate(skill("PostgreSQL"), EXPERT, mysql).transfer()).isNull();
  }

  @Test
  void aSiblingKnownOnlyAtBeginnerDoesNotHelp() {
    SkillLevels mysql = knowing(Map.of(id("MySQL"), BEGINNER));

    assertThat(estimator.estimate(skill("PostgreSQL"), BEGINNER, mysql).transfer()).isNull();
  }

  @Test
  void aSiblingTheLearnerNeverListedIsNotClaimedAsKnown() {
    // Angular implies TypeScript, but "you already know TypeScript" must be something they said.
    SkillLevels angular = knowing(Map.of(id("Angular"), ADVANCED));

    assertThat(estimator.estimate(skill("React.js"), BEGINNER, angular).transfer()).isNull();
  }

  @Test
  void severalSiblingsAreAllNamedButTheReductionDoesNotAddUp() {
    SkillLevels databases = knowing(Map.of(id("MySQL"), ADVANCED, id("Oracle"), INTERMEDIATE));

    Effort effort = estimator.estimate(skill("PostgreSQL"), BEGINNER, databases);

    assertThat(effort.estimatedHours()).isEqualTo(7);
    assertThat(effort.transfer()).isNotNull();
    assertThat(effort.transfer().note()).contains("MySQL, Oracle");
  }

  @Test
  void rootSkillsShareNothingWithEachOther() {
    SkillLevels python = knowing(Map.of(id("Python"), EXPERT));
    Skill java = skill("Java");

    assertThat(estimator.estimate(java, BEGINNER, python).transfer()).isNull();
  }

  private static SkillLevels knowing(Map<Integer, Proficiency> stated) {
    return SkillLevels.of(stated, SkillGraphs.REAL);
  }
}
