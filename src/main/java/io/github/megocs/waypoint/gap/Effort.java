package io.github.megocs.waypoint.gap;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * How long one level of one skill should take.
 *
 * @param baseHours hours for someone with no related knowledge
 * @param estimatedHours hours for this learner, after transfer from what they already know
 * @param transfer why the estimate is lower than the base, when it is
 */
public record Effort(int baseHours, int estimatedHours, @Nullable Transfer transfer) {

  public static final int MAX_REDUCTION_PERCENT = 50;

  /** Knowledge the learner already has that shortens a step. */
  public record Transfer(List<Integer> fromSkillIds, int reductionPercent, String note) {

    public Transfer {
      fromSkillIds = List.copyOf(fromSkillIds);
      if (reductionPercent < 1 || reductionPercent > MAX_REDUCTION_PERCENT) {
        throw new IllegalArgumentException(
            "A transfer reduces effort by 1 to %d percent".formatted(MAX_REDUCTION_PERCENT));
      }
    }
  }

  public static Effort of(int baseHours, @Nullable Transfer transfer) {
    int percent = transfer == null ? 0 : transfer.reductionPercent();
    int estimated = Math.max(1, Math.round(baseHours * (100 - percent) / 100f));
    return new Effort(baseHours, estimated, transfer);
  }
}
