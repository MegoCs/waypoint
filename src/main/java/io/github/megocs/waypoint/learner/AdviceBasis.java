package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.skill.Proficiency;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What tailored advice to a learner takes for granted: the goal it works towards and the levels it
 * builds on. Comparing it with the learner at a later time tells whether the advice can still be
 * trusted.
 *
 * @param goal what the learner was aiming for, {@code null} when they had no goal yet
 * @param statedLevels what the learner said they knew, by skill id
 */
public record AdviceBasis(@Nullable Goal goal, Map<Integer, Proficiency> statedLevels) {

  public AdviceBasis {
    statedLevels = Map.copyOf(statedLevels);
  }

  public static AdviceBasis of(Learner learner) {
    return new AdviceBasis(learner.goal().orElse(null), learner.statedLevels());
  }

  /**
   * Whether the learner still has this goal and knows each of these skills at least this well.
   * Having learned more since then does not make advice wrong.
   */
  public boolean stillHoldsFor(Learner learner) {
    return learner.goal().equals(Optional.ofNullable(goal))
        && statedLevels.entrySet().stream()
            .allMatch(stated -> learner.statedLevel(stated.getKey()).isAtLeast(stated.getValue()));
  }
}
