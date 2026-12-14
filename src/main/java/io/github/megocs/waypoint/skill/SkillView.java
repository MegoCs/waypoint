package io.github.megocs.waypoint.skill;

import org.jspecify.annotations.Nullable;

/**
 * @param parentId the broader skill this one builds on; {@code null} for a root of the graph
 */
record SkillView(int id, String name, @Nullable Integer parentId) {

  static SkillView of(Skill skill) {
    return new SkillView(skill.id(), skill.name(), skill.parentId());
  }
}
