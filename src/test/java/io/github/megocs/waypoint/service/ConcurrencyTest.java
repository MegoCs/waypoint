package io.github.megocs.waypoint.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.agent.AgentAnswers;
import io.github.megocs.waypoint.learner.Learner;
import io.github.megocs.waypoint.learner.StaleLearnerException;
import io.github.megocs.waypoint.path.PathChange;
import io.github.megocs.waypoint.path.PathReport;
import io.github.megocs.waypoint.path.PathStep;
import io.github.megocs.waypoint.skill.Proficiency;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.RepeatedTest;

/** Requests for the same learner that arrive at the same moment. */
class ConcurrencyTest extends ServiceIntegrationTest {

  private static final List<Integer> SKILLS =
      List.of(JAVA, DOCKER, GIT, KUBERNETES, SPRING_BOOT, GOLANG);

  @RepeatedTest(40)
  void noProfileUpdateIsLostWhenClientsRetryConflicts() throws InterruptedException {
    UUID learnerId = registerCsharpDeveloper();

    List<@Nullable Throwable> failures =
        atTheSameTime(
            SKILLS.stream()
                .<Runnable>map(skillId -> () -> rateRetryingConflicts(learnerId, skillId))
                .toList());

    assertThat(failures).containsOnlyNulls();
    assertThat(learners.get(learnerId).statedLevels())
        .containsOnlyKeys(CSHARP, JAVA, DOCKER, GIT, KUBERNETES, SPRING_BOOT, GOLANG);
  }

  /** What a well-behaved client does with a 409: reload and try again. */
  private void rateRetryingConflicts(UUID learnerId, int skillId) {
    while (true) {
      try {
        learners.rateSkill(learnerId, skill(skillId, Proficiency.BEGINNER));
        return;
      } catch (StaleLearnerException conflict) {
        // Someone else was first, so there is progress and this ends.
      }
    }
  }

  @RepeatedTest(5)
  void generatingSeveralTimesAtOnceGivesOnePath() throws InterruptedException {
    UUID learnerId = registerWithJavaBackendGoal();
    for (int i = 0; i < 4; i++) {
      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For you", 40, CSHARP));
    }

    List<@Nullable Throwable> failures =
        atTheSameTime(Collections.nCopies(4, () -> paths.generate(learnerId, true)));

    assertThat(failures).containsOnlyNulls();
    PathReport report = paths.get(learnerId);
    assertThat(report.path().steps()).extracting(PathStep::key).doesNotHaveDuplicates();
    assertThat(report.path().revision()).isOne();
    assertThat(report.recentChanges())
        .filteredOn(change -> change.kind() == PathChange.Kind.PATH_CREATED)
        .hasSize(1);
  }

  @RepeatedTest(10)
  void finishingAStepWhileTheProfileChangesNeverDeadlocks() throws InterruptedException {
    UUID learnerId = registerWithJavaBackendGoal();
    PathStep first = paths.generate(learnerId, true).path().nextStep().orElseThrow();

    List<@Nullable Throwable> failures =
        atTheSameTime(
            List.of(
                () -> paths.completeStep(learnerId, first.id()),
                () -> learners.rateSkill(learnerId, skill(GIT, Proficiency.EXPERT)),
                () -> learners.requireSkill(learnerId, KUBERNETES, Proficiency.BEGINNER)));

    assertThat(failures)
        .filteredOn(failure -> failure != null)
        .hasOnlyElementsOfType(StaleLearnerException.class);
  }

  @RepeatedTest(5)
  void twoStepsFinishedAtOnceBothCount() throws InterruptedException {
    UUID learnerId = registerWithJavaBackendGoal();
    List<PathStep> nextTwo = paths.generate(learnerId, true).path().pendingSteps().subList(0, 2);

    List<@Nullable Throwable> failures =
        atTheSameTime(
            nextTwo.stream()
                .<Runnable>map(step -> () -> paths.completeStep(learnerId, step.id()))
                .toList());

    assertThat(failures).containsOnlyNulls();
    Learner learner = learners.get(learnerId);
    assertThat(paths.get(learnerId).progress().completedSteps()).isEqualTo(2);
    assertThat(nextTwo)
        .allSatisfy(
            step -> assertThat(learner.statedLevel(step.skillId())).isEqualTo(step.toLevel()));
  }

  @RepeatedTest(5)
  void aDoubleClickFinishesAStepOnce() throws InterruptedException {
    UUID learnerId = registerWithJavaBackendGoal();
    PathStep first = paths.generate(learnerId, true).path().nextStep().orElseThrow();

    List<@Nullable Throwable> failures =
        atTheSameTime(Collections.nCopies(2, () -> paths.completeStep(learnerId, first.id())));

    assertThat(failures).containsOnlyNulls();
    assertThat(paths.get(learnerId).recentChanges())
        .filteredOn(change -> change.kind() == PathChange.Kind.STEP_COMPLETED)
        .hasSize(1);
  }

  /** Starts all actions together; returns what each one threw, or {@code null}, in order. */
  private static List<@Nullable Throwable> atTheSameTime(List<Runnable> actions)
      throws InterruptedException {
    var start = new CyclicBarrier(actions.size());
    List<@Nullable Throwable> failures = new ArrayList<>();
    try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<?>> running = new ArrayList<>();
      for (Runnable action : actions) {
        running.add(
            executor.submit(() -> {
              start.await();
              action.run();
              return null;
            }));
      }
      for (Future<?> future : running) {
        try {
          future.get();
          failures.add(null);
        } catch (ExecutionException e) {
          failures.add(e.getCause());
        }
      }
    }
    return failures;
  }
}
