package io.github.megocs.waypoint.path;

import static io.github.megocs.waypoint.path.PathChange.Kind.EFFORT_ADJUSTED;
import static io.github.megocs.waypoint.path.PathChange.Kind.PATH_CREATED;
import static io.github.megocs.waypoint.path.PathChange.Kind.STEP_ADDED;
import static io.github.megocs.waypoint.path.PathChange.Kind.STEP_COMPLETED;
import static io.github.megocs.waypoint.path.PathChange.Kind.STEP_REMOVED;
import static io.github.megocs.waypoint.path.StepDrafts.advice;
import static io.github.megocs.waypoint.path.StepDrafts.draft;
import static io.github.megocs.waypoint.skill.Proficiency.ADVANCED;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LearningPathTest {

  private static final Instant NOW = Instant.parse("2026-12-14T09:00:00Z");
  private static final Instant LATER = NOW.plus(Duration.ofDays(3));

  private static final StepDraft JAVA_BEGINNER = draft("Java", BEGINNER, 15);
  private static final StepDraft JAVA_INTERMEDIATE = draft("Java", INTERMEDIATE, 45);
  private static final StepDraft DOCKER_BEGINNER = draft("Docker", BEGINNER, 10);
  private static final StepDraft DOCKER_INTERMEDIATE = draft("Docker", INTERMEDIATE, 30);
  private static final StepDraft GIT_BEGINNER = draft("Git", BEGINNER, 10);

  private final LearningPath path = LearningPath.start(UUID.randomUUID(), UUID.randomUUID(), NOW);

  @Nested
  class Replanning {

    @Test
    void theFirstPlanIsRecordedAsOneChange() {
      boolean changed = replan("Path created", JAVA_BEGINNER, DOCKER_BEGINNER);

      assertThat(changed).isTrue();
      assertThat(path.revision()).isEqualTo(1);
      assertThat(keys()).containsExactly(JAVA_BEGINNER.key(), DOCKER_BEGINNER.key());
      assertThat(path.finishedSteps()).isEmpty();
      assertThat(path.steps()).extracting(PathStep::addedInRevision).containsOnly(1);
      assertThat(path.drainUnsavedChanges())
          .containsExactly(
              new PathChange(1, PATH_CREATED, null, null, "Path created (2 steps)", NOW));
    }

    @Test
    void aFirstPlanWithoutStepsStillCreatesThePath() {
      assertThat(replan("Nothing to learn")).isTrue();

      assertThat(path.revision()).isEqualTo(1);
      assertThat(path.nextStep()).isEmpty();
      assertThat(path.drainUnsavedChanges())
          .extracting(PathChange::kind)
          .containsExactly(PATH_CREATED);
    }

    @Test
    void additionsAndRemovalsAreRecordedWithTheReason() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER);

      boolean changed = replan("Goal set: Git guru", JAVA_BEGINNER, GIT_BEGINNER);

      assertThat(changed).isTrue();
      assertThat(path.revision()).isEqualTo(2);
      assertThat(step(GIT_BEGINNER).addedInRevision()).isEqualTo(2);
      assertThat(step(JAVA_BEGINNER).addedInRevision()).isEqualTo(1);
      assertThat(path.drainUnsavedChanges())
          .containsExactly(
              change(2, STEP_ADDED, GIT_BEGINNER, "Goal set: Git guru"),
              change(2, STEP_REMOVED, DOCKER_BEGINNER, "Goal set: Git guru"));
    }

    @Test
    void removalsAreRecordedInPathOrder() {
      StepDraft[] drafts = {
        GIT_BEGINNER,
        DOCKER_BEGINNER,
        JAVA_BEGINNER,
        draft("Redis", BEGINNER, 10),
        DOCKER_INTERMEDIATE,
        JAVA_INTERMEDIATE,
        draft("AWS", INTERMEDIATE, 45),
        draft("Docker", ADVANCED, 60)
      };
      planned(drafts);
      List<StepKey> pathOrder = keys();

      replan("Goal set: something else");

      assertThat(path.drainUnsavedChanges())
          .extracting(change -> new StepKey(change.skillId(), change.toLevel()))
          .containsExactlyElementsOf(pathOrder);
    }

    @Test
    void pendingStepsThatAreStillWantedKeepTheirIdentityInTheNewOrder() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER);
      UUID java = step(JAVA_BEGINNER).id();
      UUID docker = step(DOCKER_BEGINNER).id();

      replan("Requirement set: Git", DOCKER_BEGINNER, GIT_BEGINNER, JAVA_BEGINNER);

      assertThat(path.steps())
          .extracting(PathStep::id)
          .containsExactly(docker, step(GIT_BEGINNER).id(), java);
    }

    @Test
    void theSameSetOfStepsInAnotherOrderIsNotANewRevision() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER);

      boolean changed = replan("Path regenerated", DOCKER_BEGINNER, JAVA_BEGINNER);

      assertThat(changed).isFalse();
      assertThat(path.revision()).isEqualTo(1);
      assertThat(path.drainUnsavedChanges()).isEmpty();
      assertThat(keys()).containsExactly(DOCKER_BEGINNER.key(), JAVA_BEGINNER.key());
    }

    @Test
    void replanKeepsFinishedSteps() {
      planned(JAVA_BEGINNER, JAVA_INTERMEDIATE, DOCKER_BEGINNER);
      PathStep finished = path.complete(step(JAVA_BEGINNER).id(), NOW);

      replan("Goal set: Git guru", GIT_BEGINNER);

      assertThat(path.steps()).first().isEqualTo(finished);
      assertThat(keys()).containsExactly(JAVA_BEGINNER.key(), GIT_BEGINNER.key());
    }

    @Test
    void finishedStepsAreNotReportedAsRemoved() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER);
      finished(JAVA_BEGINNER);

      assertThat(replan("Completed Java at Beginner", DOCKER_BEGINNER)).isFalse();
      assertThat(path.drainUnsavedChanges()).isEmpty();
    }

    @Test
    void aFinishedStepThatIsWantedAgainIsReopenedAsANewStep() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER);
      PathStep finished = finished(JAVA_BEGINNER);

      replan("Profile updated: Java removed", JAVA_BEGINNER, DOCKER_BEGINNER);

      assertThat(keys()).containsExactly(JAVA_BEGINNER.key(), DOCKER_BEGINNER.key());
      assertThat(path.finishedSteps()).isEmpty();
      assertThat(step(JAVA_BEGINNER).id()).isNotEqualTo(finished.id());
      assertThat(path.drainUnsavedChanges())
          .containsExactly(change(2, STEP_ADDED, JAVA_BEGINNER, "Profile updated: Java removed"));
    }

    @Test
    void tailoredStepsKeepTheCoachsWordAndEstimate() {
      planned(JAVA_BEGINNER);
      path.tailor(Map.of(JAVA_BEGINNER.key(), advice(40)), NOW);

      replan("Path regenerated", draft("Java", BEGINNER, 15, 11, "You know C# now"));

      assertThat(step(JAVA_BEGINNER).guidance()).isEqualTo(advice(40).guidance());
      assertThat(step(JAVA_BEGINNER).estimatedHours()).isEqualTo(9);
    }

    @Test
    void standardStepsFollowThePlannersLatestEstimate() {
      planned(JAVA_BEGINNER);

      replan("Path regenerated", draft("Java", BEGINNER, 15, 11, "You know C# now"));

      assertThat(step(JAVA_BEGINNER).estimatedHours()).isEqualTo(11);
      assertThat(step(JAVA_BEGINNER).guidance().transferNote()).isEqualTo("You know C# now");
    }

    @Test
    void outdatedAdviceGivesWayToStandardGuidanceAndThePlannersEstimate() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER);
      path.tailor(Map.of(JAVA_BEGINNER.key(), advice(40)), NOW);
      PathStep tailored = step(JAVA_BEGINNER);
      path.drainUnsavedChanges();

      path.replanDroppingAdvice(
          List.of(JAVA_BEGINNER, GIT_BEGINNER),
          "Profile updated: C# removed",
          UUID::randomUUID,
          LATER);

      assertThat(step(JAVA_BEGINNER).id()).isEqualTo(tailored.id());
      assertThat(step(JAVA_BEGINNER).guidance()).isEqualTo(JAVA_BEGINNER.guidance());
      assertThat(step(JAVA_BEGINNER).estimatedHours()).isEqualTo(15);
      assertThat(path.drainUnsavedChanges())
          .filteredOn(change -> change.kind() == EFFORT_ADJUSTED)
          .singleElement()
          .satisfies(change -> {
            assertThat(change.skillId()).isEqualTo(JAVA_BEGINNER.key().skillId());
            assertThat(change.reason())
                .isEqualTo(
                    "15 h instead of 9 h. The earlier advice no longer applies"
                        + " (Profile updated: C# removed)");
          });
    }

    @Test
    void droppingAdviceMakesRoomForNewAdvice() {
      planned(JAVA_BEGINNER);
      path.tailor(Map.of(JAVA_BEGINNER.key(), advice(40)), NOW);
      path.replanDroppingAdvice(
          List.of(JAVA_BEGINNER), "Goal set: Git guru", UUID::randomUUID, LATER);

      path.tailor(Map.of(JAVA_BEGINNER.key(), advice(20)), LATER);

      assertThat(step(JAVA_BEGINNER).guidance()).isEqualTo(advice(20).guidance());
      assertThat(step(JAVA_BEGINNER).estimatedHours()).isEqualTo(12);
    }

    @Test
    void droppingAdviceLeavesFinishedStepsWithTheirs() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER);
      path.tailor(Map.of(JAVA_BEGINNER.key(), advice(40)), NOW);
      PathStep finished = finished(JAVA_BEGINNER);

      path.replanDroppingAdvice(
          List.of(DOCKER_BEGINNER), "Goal set: Containers", UUID::randomUUID, LATER);

      assertThat(finished.guidance().isStandard()).isFalse();
      assertThat(path.finishedSteps()).containsExactly(finished);
    }

    @Test
    void droppingAdviceLeavesStandardStepsAlone() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER);
      PathStep finished = finished(JAVA_BEGINNER);

      path.replanDroppingAdvice(
          List.of(DOCKER_BEGINNER), "Goal set: Containers", UUID::randomUUID, LATER);

      assertThat(path.finishedSteps()).containsExactly(finished);
      assertThat(step(DOCKER_BEGINNER).guidance().isStandard()).isTrue();
      assertThat(path.drainUnsavedChanges()).isEmpty();
    }
  }

  @Nested
  class Completing {

    @Test
    void finishedStepsComeFirstInTheOrderTheyWereFinished() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER, GIT_BEGINNER);

      path.complete(step(GIT_BEGINNER).id(), NOW);
      path.complete(step(DOCKER_BEGINNER).id(), LATER);

      assertThat(keys())
          .containsExactly(GIT_BEGINNER.key(), DOCKER_BEGINNER.key(), JAVA_BEGINNER.key());
      assertThat(path.finishedSteps())
          .extracting(PathStep::completedAt)
          .containsExactly(NOW, LATER);
      assertThat(path.nextStep()).contains(step(JAVA_BEGINNER));
    }

    @Test
    void completingIsRecordedWithoutStartingANewRevision() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER);

      path.complete(step(JAVA_BEGINNER).id(), NOW);

      assertThat(path.revision()).isEqualTo(1);
      assertThat(path.drainUnsavedChanges())
          .containsExactly(change(1, STEP_COMPLETED, JAVA_BEGINNER, "Marked as done"));
    }

    @Test
    void completingTwiceChangesNothing() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER);
      PathStep done = finished(JAVA_BEGINNER);

      assertThat(path.complete(done.id(), LATER)).isEqualTo(done);
      assertThat(step(JAVA_BEGINNER).completedAt()).isEqualTo(NOW);
      assertThat(path.drainUnsavedChanges()).isEmpty();
    }

    @Test
    void anUnknownStepIsReportedAndLeavesThePathAlone() {
      planned(JAVA_BEGINNER);

      assertThatExceptionOfType(StepNotFoundException.class)
          .isThrownBy(() -> path.complete(UUID.randomUUID(), NOW));
      assertThat(path.finishedSteps()).isEmpty();
    }
  }

  @Nested
  class Tailoring {

    @ParameterizedTest
    @CsvSource({"-20, 30", "0, 30", "20, 24", "50, 15", "95, 15"})
    void theReductionIsClampedToHalfTheBaseHours(int claimedPercent, int expectedHours) {
      planned(DOCKER_INTERMEDIATE);

      path.tailor(Map.of(DOCKER_INTERMEDIATE.key(), advice(claimedPercent)), NOW);

      assertThat(step(DOCKER_INTERMEDIATE).estimatedHours()).isEqualTo(expectedHours);
      assertThat(step(DOCKER_INTERMEDIATE).baseHours()).isEqualTo(30);
    }

    @Test
    void anEstimateIsNeverRaised() {
      // The graph already found a 30 percent transfer; the coach is less optimistic.
      StepDraft postgres = draft("PostgreSQL", BEGINNER, 10, 7, "You already know MySQL");
      planned(postgres);

      path.tailor(Map.of(postgres.key(), advice(10)), NOW);

      assertThat(step(postgres).estimatedHours()).isEqualTo(7);
      assertThat(step(postgres).guidance()).isEqualTo(advice(10).guidance());
      assertThat(path.drainUnsavedChanges()).isEmpty();
    }

    @Test
    void aLoweredEstimateIsRecordedWithTheCoachsReason() {
      planned(DOCKER_INTERMEDIATE);

      path.tailor(Map.of(DOCKER_INTERMEDIATE.key(), advice(20, "C# carries over.")), NOW);

      assertThat(path.revision()).isEqualTo(1);
      assertThat(path.drainUnsavedChanges())
          .containsExactly(
              change(
                  1,
                  EFFORT_ADJUSTED,
                  DOCKER_INTERMEDIATE,
                  "24 h instead of 30 h. C# carries over."));
    }

    @Test
    void aLoweredEstimateIsExplainedEvenWhenTheCoachGaveNoReason() {
      planned(DOCKER_INTERMEDIATE);

      path.tailor(Map.of(DOCKER_INTERMEDIATE.key(), advice(20, null)), NOW);

      assertThat(path.drainUnsavedChanges())
          .extracting(PathChange::reason)
          .containsExactly("24 h instead of 30 h. The coach expects this to go faster for you");
    }

    @Test
    void finishedStepsAndStepsThatAreGoneAreSkipped() {
      planned(JAVA_BEGINNER, DOCKER_BEGINNER);
      PathStep done = finished(JAVA_BEGINNER);

      int tailored =
          path.tailor(
              Map.of(JAVA_BEGINNER.key(), advice(50), GIT_BEGINNER.key(), advice(50)), LATER);

      assertThat(tailored).isZero();
      assertThat(step(JAVA_BEGINNER)).isEqualTo(done);
      assertThat(step(DOCKER_BEGINNER).guidance().isStandard()).isTrue();
      assertThat(path.drainUnsavedChanges()).isEmpty();
    }
  }

  /** Plans the path and forgets the history of doing so, as if it had been saved. */
  private void planned(StepDraft... drafts) {
    replan("Path created", drafts);
    path.drainUnsavedChanges();
  }

  /** Completes a step and forgets the history of doing so, as if it had been saved. */
  private PathStep finished(StepDraft draft) {
    PathStep done = path.complete(step(draft).id(), NOW);
    path.drainUnsavedChanges();
    return done;
  }

  private boolean replan(String reason, StepDraft... drafts) {
    return path.replan(List.of(drafts), reason, UUID::randomUUID, NOW);
  }

  private PathStep step(StepDraft draft) {
    return path.steps().stream()
        .filter(step -> step.key().equals(draft.key()))
        .findFirst()
        .orElseThrow();
  }

  private List<StepKey> keys() {
    return path.steps().stream().map(PathStep::key).toList();
  }

  private static PathChange change(
      int revision, PathChange.Kind kind, StepDraft step, String reason) {
    return PathChange.ofStep(revision, kind, step.key(), reason, NOW);
  }
}
