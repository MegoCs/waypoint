package io.github.megocs.waypoint.path;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.path.PathStep.Status;
import io.github.megocs.waypoint.skill.Proficiency;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProgressTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);
  private static final Instant EARLIER = Instant.parse("2026-12-01T18:00:00Z");

  @Test
  void thePercentageCountsHoursNotSteps() {
    Progress progress = progress(10, done(10), pending(30));

    assertThat(progress.totalSteps()).isEqualTo(2);
    assertThat(progress.completedSteps()).isEqualTo(1);
    assertThat(progress.hoursCompleted()).isEqualTo(10);
    assertThat(progress.hoursRemaining()).isEqualTo(30);
    assertThat(progress.percentComplete()).isEqualTo(25);
    assertThat(progress.isComplete()).isFalse();
  }

  @Test
  void aPathWithWorkLeftIsNeverShownAsAllDone() {
    Progress progress = progress(10, done(1800), pending(5));

    assertThat(progress.isComplete()).isFalse();
    assertThat(progress.percentComplete()).isEqualTo(99);
  }

  @Test
  void eachPendingStepIsProjectedFromTodayAndTheHoursBeforeIt() {
    PathStep first = pending(10);
    PathStep second = pending(30);

    Progress progress = progress(10, done(80), first, second);

    assertThat(progress.projectedFinishByStep()).containsOnlyKeys(first.id(), second.id());
    assertThat(progress.projectedFinishOf(first.id())).contains(TODAY.plusWeeks(1));
    assertThat(progress.projectedFinishOf(second.id())).contains(TODAY.plusWeeks(4));
    assertThat(progress.projectedCompletion()).isEqualTo(TODAY.plusWeeks(4));
    assertThat(progress.nextStepId()).isEqualTo(first.id());
  }

  @ParameterizedTest
  @CsvSource({"10, 80, 1", "10, 7, 10", "15, 6, 18", "45, 1, 315"})
  void aStartedDayCountsAsAWholeOne(int hours, int weeklyHours, int days) {
    assertThat(progress(weeklyHours, pending(hours)).projectedCompletion())
        .isEqualTo(TODAY.plusDays(days));
  }

  @Test
  void aMissedWeekMovesTheProjectionByAWeek() {
    LearningPath path = path(pending(20));

    assertThat(Progress.of(path, 5, TODAY).projectedCompletion()).isEqualTo(TODAY.plusWeeks(4));
    assertThat(Progress.of(path, 5, TODAY.plusWeeks(1)).projectedCompletion())
        .isEqualTo(TODAY.plusWeeks(5));
  }

  @Test
  void aFinishedPathIsCompleteAndProjectsNothing() {
    PathStep step = done(10);

    Progress progress = progress(6, step);

    assertThat(progress.isComplete()).isTrue();
    assertThat(progress.percentComplete()).isEqualTo(100);
    assertThat(progress.nextStepId()).isNull();
    assertThat(progress.projectedCompletion()).isNull();
    assertThat(progress.projectedFinishOf(step.id())).isEmpty();
  }

  @Test
  void aPathWithoutStepsIsCompleteBecauseTheGoalIsAlreadyMet() {
    Progress progress = progress(6);

    assertThat(progress.isComplete()).isTrue();
    assertThat(progress.percentComplete()).isEqualTo(100);
    assertThat(progress.projectedCompletion()).isNull();
  }

  private static Progress progress(int weeklyHours, PathStep... steps) {
    return Progress.of(path(steps), weeklyHours, TODAY);
  }

  private static LearningPath path(PathStep... steps) {
    return LearningPath.restore(UUID.randomUUID(), UUID.randomUUID(), EARLIER, 1, List.of(steps));
  }

  private static PathStep done(int hours) {
    return step(hours, Status.DONE);
  }

  private static PathStep pending(int hours) {
    return step(hours, Status.PENDING);
  }

  private static PathStep step(int hours, Status status) {
    return new PathStep(
        UUID.randomUUID(),
        1,
        Proficiency.BEGINNER,
        hours,
        hours,
        status,
        status == Status.DONE ? EARLIER : null,
        1,
        new StepGuidance(StepGuidance.Source.RULES, List.of(), "", "", null));
  }
}
