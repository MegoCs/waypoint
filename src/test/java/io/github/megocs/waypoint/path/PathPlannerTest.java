package io.github.megocs.waypoint.path;

import static io.github.megocs.waypoint.learner.LearnerFixture.learner;
import static io.github.megocs.waypoint.skill.Proficiency.ADVANCED;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.EXPERT;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static io.github.megocs.waypoint.skill.SkillGraphs.id;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.learner.LearnerFixture;
import java.util.List;
import org.junit.jupiter.api.Test;

class PathPlannerTest {

  @Test
  void everyMissingLevelBecomesAStepOfItsOwn() {
    assertThat(plan(learner().knows("Docker", BEGINNER).needs("Docker", EXPERT)))
        .containsExactly("Docker INTERMEDIATE", "Docker ADVANCED", "Docker EXPERT");
  }

  @Test
  void requirementsThatAreMetNeedNoSteps() {
    LearnerFixture learner =
        learner()
            .knows("Docker", ADVANCED)
            .needs("Docker", INTERMEDIATE)
            .knows("Spring Boot", ADVANCED)
            .needs("Java", INTERMEDIATE); // implied by Spring Boot

    assertThat(plan(learner)).isEmpty();
  }

  @Test
  void aFoundationReachesItsPrerequisiteLevelBeforeTheSkillBuiltOnIt() {
    assertThat(plan(learner().needs("Spring Boot", ADVANCED).needs("Java", INTERMEDIATE)))
        .containsExactly(
            "Java BEGINNER",
            "Spring Boot BEGINNER",
            "Java INTERMEDIATE",
            "Spring Boot INTERMEDIATE",
            "Spring Boot ADVANCED");
  }

  @Test
  void breadthComesBeforeDepthAcrossUnrelatedSkills() {
    assertThat(plan(learner().needs("Docker", ADVANCED).needs("Git", INTERMEDIATE)))
        .containsExactly(
            "Docker BEGINNER",
            "Git BEGINNER",
            "Docker INTERMEDIATE",
            "Git INTERMEDIATE",
            "Docker ADVANCED");
  }

  @Test
  void aFoundationTheLearnerChoseToKeepLowIsNotPlannedHigher() {
    // The foundation rule asks for intermediate JavaScript; this learner settled for beginner.
    assertThat(plan(learner().needs("TypeScript", ADVANCED).needs("JavaScript", BEGINNER)))
        .containsExactly(
            "JavaScript BEGINNER",
            "TypeScript BEGINNER",
            "TypeScript INTERMEDIATE",
            "TypeScript ADVANCED");
  }

  @Test
  void theOrderInWhichRequirementsWereAddedDoesNotMatter() {
    LearnerFixture oneOrder =
        learner()
            .needs("React.js", ADVANCED)
            .needs("JavaScript", INTERMEDIATE)
            .needs("Docker", BEGINNER)
            .needs("Angular", BEGINNER);
    LearnerFixture anotherOrder =
        learner()
            .needs("Angular", BEGINNER)
            .needs("Docker", BEGINNER)
            .needs("JavaScript", INTERMEDIATE)
            .needs("React.js", ADVANCED);

    assertThat(plan(oneOrder)).isEqualTo(plan(anotherOrder));
  }

  @Test
  void aStepCarriesTheEstimateAndTheReasonItIsShorter() {
    StepDraft step =
        PathPlanners.REAL
            .plan(learner().knows("MySQL", ADVANCED).needs("PostgreSQL", BEGINNER).build())
            .getFirst();

    assertThat(step.key()).isEqualTo(new StepKey(id("PostgreSQL"), BEGINNER));
    assertThat(step.effort().baseHours()).isEqualTo(10);
    assertThat(step.effort().estimatedHours()).isEqualTo(7);
    assertThat(step.guidance().transferNote()).contains("You already know MySQL");
  }

  private static List<String> plan(LearnerFixture learner) {
    return PathPlanners.REAL.plan(learner.build()).stream()
        .map(step -> step.skill().name() + " " + step.toLevel())
        .toList();
  }
}
