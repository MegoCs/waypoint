package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.learner.Learner;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Tailors steps to a particular learner: what to focus on given what they already know, and how
 * much faster that makes the step. Implementations must always answer; when tailoring is not
 * possible they return no advice and say why, and the steps keep their standard guidance.
 */
public interface StepCoach {

  Coaching advise(Learner learner, List<PathStep> steps);

  /**
   * @param advice tailored guidance for the steps the coach could help with
   * @param notice set when the learner should know something, for example that the LLM was
   *     unavailable and the steps kept their standard guidance
   */
  record Coaching(Map<StepKey, Advice> advice, @Nullable String notice) {

    public Coaching {
      advice = Map.copyOf(advice);
    }

    public static Coaching none(String notice) {
      return new Coaching(Map.of(), notice);
    }
  }

  /**
   * @param effortReductionPercent how much shorter the step is for this learner, 0 to 50; the path
   *     clamps whatever it is given
   */
  record Advice(StepGuidance guidance, int effortReductionPercent) {}
}
