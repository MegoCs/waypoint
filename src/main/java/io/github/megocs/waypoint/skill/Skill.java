package io.github.megocs.waypoint.skill;

import java.util.OptionalInt;
import org.jspecify.annotations.Nullable;

/**
 * A node of the skill graph. A skill's parent is the broader skill it builds on (TypeScript builds
 * on JavaScript), which is why parents are treated as foundations when planning.
 */
public record Skill(int id, String name, @Nullable Integer parentId) {

  public Skill {
    if (name.isBlank()) {
      throw new IllegalArgumentException("Skill " + id + " has no name");
    }
  }

  public OptionalInt parent() {
    return parentId == null ? OptionalInt.empty() : OptionalInt.of(parentId);
  }

  public boolean isRoot() {
    return parentId == null;
  }
}
