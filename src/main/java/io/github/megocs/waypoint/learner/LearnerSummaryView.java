package io.github.megocs.waypoint.learner;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A learner as shown in a pick list. */
record LearnerSummaryView(
    UUID id, String displayName, @Nullable String goalTitle, Instant createdAt) {

  static LearnerSummaryView of(LearnerRepository.Summary summary) {
    return new LearnerSummaryView(
        summary.id(), summary.displayName(), summary.goalTitle(), summary.createdAt());
  }
}
