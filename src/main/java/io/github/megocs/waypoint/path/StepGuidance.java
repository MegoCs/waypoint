package io.github.megocs.waypoint.path;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What to do in a step and how to know it is finished.
 *
 * @param source who wrote it: the LLM coach, or the standard text every step starts with
 * @param focus what to concentrate on, most important first
 * @param practice one concrete exercise
 * @param doneWhen an observable finish line
 * @param transferNote what the learner can skip or reuse from what they already know
 */
public record StepGuidance(
    Source source,
    List<String> focus,
    String practice,
    String doneWhen,
    @Nullable String transferNote) {

  public enum Source {
    AGENT,
    RULES
  }

  public StepGuidance {
    focus = List.copyOf(focus);
  }

  @JsonIgnore
  public boolean isStandard() {
    return source == Source.RULES;
  }
}
