package io.github.megocs.waypoint.path;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A path together with everything needed to answer "where am I, what is next and what changed".
 *
 * @param recentChanges the latest history entries, newest first
 * @param notice something the learner should know about this request, for example that the LLM
 *     coach was unavailable and steps kept their standard guidance
 */
public record PathReport(
    LearningPath path, Progress progress, List<PathChange> recentChanges, @Nullable String notice) {

  public PathReport {
    recentChanges = List.copyOf(recentChanges);
  }
}
