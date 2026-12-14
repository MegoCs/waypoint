package io.github.megocs.waypoint.learner;

import com.fasterxml.jackson.annotation.JsonCreator;
import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalKind;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * The two ways to set a goal share one endpoint but have different mandatory fields. Deciding which
 * one a body is while reading it leaves each form with its own plain constraints and gives the
 * controller two cases to switch over instead of a bag of nullable fields.
 */
@Schema(oneOf = {SetGoalRequest.FreeTextGoal.class, SetGoalRequest.TemplateGoal.class})
sealed interface SetGoalRequest {

  /** A goal in the learner's own words, to be interpreted. */
  record FreeTextGoal(
      @NotNull GoalKind kind,
      @NotBlank @Size(max = Goal.MAX_TITLE_LENGTH) @PlainText String title,
      @Size(max = Goal.MAX_DESCRIPTION_LENGTH) @PlainText(multiline = true)
          @Nullable String description)
      implements SetGoalRequest {

    Goal toGoal() {
      return new Goal(kind, title, description == null ? "" : description);
    }
  }

  /** A ready-made goal picked from the catalog. */
  record TemplateGoal(@NotBlank String templateId) implements SetGoalRequest {}

  @JsonCreator
  static SetGoalRequest of(
      @Nullable String templateId,
      @Nullable GoalKind kind,
      @Nullable String title,
      @Nullable String description) {
    if (templateId == null) {
      return new FreeTextGoal(kind, title, description);
    }
    if (kind != null || title != null) {
      throw new IllegalArgumentException(
          "A goal needs either a templateId, or a kind and a title, but not both");
    }
    return new TemplateGoal(templateId);
  }
}
