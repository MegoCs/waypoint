package io.github.megocs.waypoint.gap;

import static io.github.megocs.waypoint.learner.LearnerFixture.learner;
import static io.github.megocs.waypoint.skill.Proficiency.ADVANCED;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static io.github.megocs.waypoint.skill.SkillGraphs.skill;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import io.github.megocs.waypoint.learner.LearnerFixture;
import io.github.megocs.waypoint.skill.SkillGraphs;
import org.junit.jupiter.api.Test;

class GapAnalyzerTest {

  private final GapAnalyzer analyzer =
      new GapAnalyzer(SkillGraphs.REAL, new EffortEstimator(SkillGraphs.REAL));

  @Test
  void aSkillTheLearnerDoesNotKnowIsMissing() {
    GapItem docker = onlyItem(learner().needs("Docker", INTERMEDIATE));

    assertThat(docker.status()).isEqualTo(GapItem.Status.MISSING);
    assertThat(docker.levelsToGain()).containsExactly(BEGINNER, INTERMEDIATE);
    assertThat(docker.estimatedHours()).isEqualTo(10 + 30);
  }

  @Test
  void aSkillKnownBelowTheTargetIsPartialAndCostsOnlyTheRemainingLevels() {
    GapItem docker = onlyItem(learner().knows("Docker", INTERMEDIATE).needs("Docker", ADVANCED));

    assertThat(docker.status()).isEqualTo(GapItem.Status.PARTIAL);
    assertThat(docker.levelsToGain()).containsExactly(ADVANCED);
    assertThat(docker.estimatedHours()).isEqualTo(60);
  }

  @Test
  void aSkillKnownAtOrAboveTheTargetIsMetAndCostsNothing() {
    GapItem docker = onlyItem(learner().knows("Docker", ADVANCED).needs("Docker", INTERMEDIATE));

    assertThat(docker.status()).isEqualTo(GapItem.Status.MET);
    assertThat(docker.isOpen()).isFalse();
    assertThat(docker.levelsToGain()).isEmpty();
    assertThat(docker.estimatedHours()).isZero();
  }

  @Test
  void aFoundationImpliedByAKnownSkillIsNotTaughtAgain() {
    GapItem java =
        onlyItem(learner().knows("Spring Boot", INTERMEDIATE).needs("Java", INTERMEDIATE));

    assertThat(java.status()).isEqualTo(GapItem.Status.PARTIAL);
    assertThat(java.known().inferredFrom()).isEqualTo(skill("Spring Boot"));
    assertThat(java.estimatedHours()).isEqualTo(45); // INTERMEDIATE only, as a foundation
  }

  @Test
  void aKnownSiblingLowersTheHoursOfEachEarlyLevel() {
    GapItem postgres = onlyItem(learner().knows("MySQL", ADVANCED).needs("PostgreSQL", ADVANCED));

    assertThat(postgres.estimatedHours()).isEqualTo(7 + 26 + 60);
  }

  @Test
  void missingSkillsComeFirstThenPartialThenMetEachByName() {
    GapAnalysis analysis =
        analyze(
            learner()
                .knows("Git", ADVANCED)
                .knows("Docker", BEGINNER)
                .knows("AWS", BEGINNER)
                .needs("Git", INTERMEDIATE)
                .needs("Redis", BEGINNER)
                .needs("Docker", INTERMEDIATE)
                .needs("AWS", INTERMEDIATE)
                .needs("GraphQL", BEGINNER));

    assertThat(analysis.items())
        .extracting(item -> item.skill().name(), GapItem::status)
        .containsExactly(
            tuple("GraphQL", GapItem.Status.MISSING),
            tuple("Redis", GapItem.Status.MISSING),
            tuple("AWS", GapItem.Status.PARTIAL),
            tuple("Docker", GapItem.Status.PARTIAL),
            tuple("Git", GapItem.Status.MET));
    assertThat(analysis.open()).hasSize(4);
    assertThat(analysis.count(GapItem.Status.PARTIAL)).isEqualTo(2);
    assertThat(analysis.totalHours()).isEqualTo(10 + 10 + 45 + 30);
  }

  @Test
  void aLearnerWithoutRequirementsHasNoGap() {
    GapAnalysis analysis = analyze(learner().knows("Java", ADVANCED));

    assertThat(analysis.items()).isEmpty();
    assertThat(analysis.totalHours()).isZero();
  }

  private GapAnalysis analyze(LearnerFixture learner) {
    return analyzer.analyze(learner.build());
  }

  private GapItem onlyItem(LearnerFixture learner) {
    return analyze(learner).items().getFirst();
  }
}
