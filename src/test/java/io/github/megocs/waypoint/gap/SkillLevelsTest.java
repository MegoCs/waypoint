package io.github.megocs.waypoint.gap;

import static io.github.megocs.waypoint.skill.Proficiency.ADVANCED;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static io.github.megocs.waypoint.skill.Proficiency.NONE;
import static io.github.megocs.waypoint.skill.SkillGraphs.id;
import static io.github.megocs.waypoint.skill.SkillGraphs.skill;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraphs;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SkillLevelsTest {

  @ParameterizedTest
  @CsvSource({
    "BEGINNER, BEGINNER",
    "INTERMEDIATE, BEGINNER",
    "ADVANCED, INTERMEDIATE",
    "EXPERT, INTERMEDIATE",
  })
  void knowingASkillImpliesSomeCommandOfWhatItBuildsOn(
      Proficiency springBoot, Proficiency impliedJava) {
    SkillLevels levels = levels(Map.of(id("Spring Boot"), springBoot));

    assertThat(levels.of(id("Java")))
        .isEqualTo(new SkillLevels.Known(impliedJava, skill("Spring Boot")));
  }

  @Test
  void inferenceReachesEveryAncestor() {
    SkillLevels levels = levels(Map.of(id("Angular"), ADVANCED));

    assertThat(levels.levelOf(id("TypeScript"))).isEqualTo(INTERMEDIATE);
    assertThat(levels.levelOf(id("JavaScript"))).isEqualTo(INTERMEDIATE);
  }

  @Test
  void inferenceDoesNotReachDownOrSideways() {
    SkillLevels levels = levels(Map.of(id("TypeScript"), ADVANCED));

    assertThat(levels.levelOf(id("Angular"))).isEqualTo(NONE);
    assertThat(levels.levelOf(id("React.js"))).isEqualTo(NONE);
  }

  @Test
  void aStatedLevelBeatsALowerOrEqualInferredOne() {
    SkillLevels levels = levels(Map.of(id("Java"), INTERMEDIATE, id("Spring Boot"), ADVANCED));

    assertThat(levels.of(id("Java"))).isEqualTo(new SkillLevels.Known(INTERMEDIATE, null));
  }

  @Test
  void aHigherInferredLevelBeatsTheStatedOneAndSaysWhereItCameFrom() {
    SkillLevels levels = levels(Map.of(id("Java"), BEGINNER, id("Spring Boot"), ADVANCED));

    SkillLevels.Known java = levels.of(id("Java"));

    assertThat(java.level()).isEqualTo(INTERMEDIATE);
    assertThat(java.isInferred()).isTrue();
    assertThat(java.inferredFrom()).isEqualTo(skill("Spring Boot"));
  }

  @Test
  void theStrongestEvidenceIsTheOneReported() {
    SkillLevels levels = levels(Map.of(id("React.js"), BEGINNER, id("Vue.js"), ADVANCED));

    assertThat(levels.of(id("JavaScript")))
        .isEqualTo(new SkillLevels.Known(INTERMEDIATE, skill("Vue.js")));
  }

  @Test
  void anInferredSkillDoesNotCountAsStated() {
    SkillLevels levels = levels(Map.of(id("Spring Boot"), ADVANCED));

    assertThat(levels.isStated(id("Spring Boot"))).isTrue();
    assertThat(levels.isStated(id("Java"))).isFalse();
  }

  private static SkillLevels levels(Map<Integer, Proficiency> stated) {
    return SkillLevels.of(stated, SkillGraphs.REAL);
  }
}
