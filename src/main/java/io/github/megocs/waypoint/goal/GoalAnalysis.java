package io.github.megocs.waypoint.goal;

import org.jspecify.annotations.Nullable;

/**
 * How a goal was turned into requirements.
 *
 * @param source who did the interpretation
 * @param summary one or two sentences on what the goal takes
 * @param notice set when something the learner should know happened, for example the LLM was
 *     unavailable and the rule-based fallback answered instead
 */
public record GoalAnalysis(Source source, String summary, @Nullable String notice) {

  public enum Source {
    AGENT,
    RULES,
    TEMPLATE
  }

  public GoalAnalysis withNotice(String notice) {
    return new GoalAnalysis(source, summary, notice);
  }
}
