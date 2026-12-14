package io.github.megocs.waypoint.goal;

/** What a learner is working towards, in their own words. */
public record Goal(GoalKind kind, String title, String description) {

  public static final int MAX_TITLE_LENGTH = 200;
  public static final int MAX_DESCRIPTION_LENGTH = 4000;

  public Goal {
    title = title.strip();
    description = description.strip();
    if (title.isEmpty() || title.length() > MAX_TITLE_LENGTH) {
      throw new IllegalArgumentException(
          "A goal title must have 1 to %d characters".formatted(MAX_TITLE_LENGTH));
    }
    if (description.length() > MAX_DESCRIPTION_LENGTH) {
      throw new IllegalArgumentException(
          "A goal description must have at most %d characters".formatted(MAX_DESCRIPTION_LENGTH));
    }
  }

  /** Title and description together, for matching against skill names. */
  public String text() {
    return description.isEmpty() ? title : title + "\n" + description;
  }
}
