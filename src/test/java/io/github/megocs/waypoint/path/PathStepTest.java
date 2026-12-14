package io.github.megocs.waypoint.path;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.github.megocs.waypoint.path.PathStep.Status;
import io.github.megocs.waypoint.skill.Proficiency;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class PathStepTest {

  @Test
  void exactlyTheDoneStepsHaveACompletionTime() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> step(Proficiency.BEGINNER, Status.DONE, null));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> step(Proficiency.BEGINNER, Status.PENDING, Instant.EPOCH));
  }

  @Test
  void aStepCannotLeadNowhere() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> step(Proficiency.NONE, Status.PENDING, null));
  }

  private static PathStep step(Proficiency toLevel, Status status, @Nullable Instant completedAt) {
    var guidance = new StepGuidance(StepGuidance.Source.RULES, List.of(), "", "", null);
    return new PathStep(UUID.randomUUID(), 1, toLevel, 10, 10, status, completedAt, 1, guidance);
  }
}
