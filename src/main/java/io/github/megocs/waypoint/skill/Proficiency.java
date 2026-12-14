package io.github.megocs.waypoint.skill;

import java.util.List;
import java.util.stream.Stream;

/**
 * How well someone knows a skill. Ordered: every constant is a strictly higher level than the one
 * before it, so {@link #compareTo} and {@link #ordinal()} are meaningful.
 */
public enum Proficiency {
  NONE("None"),
  BEGINNER("Beginner"),
  INTERMEDIATE("Intermediate"),
  ADVANCED("Advanced"),
  EXPERT("Expert");

  private final String label;

  Proficiency(String label) {
    this.label = label;
  }

  public String label() {
    return label;
  }

  public boolean isAtLeast(Proficiency other) {
    return compareTo(other) >= 0;
  }

  public boolean isBelow(Proficiency other) {
    return compareTo(other) < 0;
  }

  /** The level one below this one; {@code NONE} has no level below it. */
  public Proficiency previous() {
    if (this == NONE) {
      throw new IllegalStateException("There is no level below NONE");
    }
    return values()[ordinal() - 1];
  }

  /** The levels to climb, in order, to get from this level up to and including {@code target}. */
  public List<Proficiency> levelsUpTo(Proficiency target) {
    return Stream.of(values())
        .filter(level -> level.compareTo(this) > 0)
        .takeWhile(target::isAtLeast)
        .toList();
  }

  public static Proficiency higherOf(Proficiency a, Proficiency b) {
    return a.isAtLeast(b) ? a : b;
  }

  public static Proficiency lowerOf(Proficiency a, Proficiency b) {
    return a.isAtLeast(b) ? b : a;
  }
}
