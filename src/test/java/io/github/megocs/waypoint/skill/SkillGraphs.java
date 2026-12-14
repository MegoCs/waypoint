package io.github.megocs.waypoint.skill;

import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

/**
 * The skill graph the service ships with, loaded by the production loader, so tests argue about
 * real skills by name instead of inventing ids.
 */
public final class SkillGraphs {

  /** Immutable, so every test can share it. */
  public static final SkillGraph REAL =
      new SkillGraphConfiguration()
          .skillGraph(new ClassPathResource("data/skills.json"), new JsonMapper());

  private SkillGraphs() {}

  public static Skill skill(String name) {
    return REAL.findByName(name)
        .orElseThrow(() -> new IllegalArgumentException("No skill is called '" + name + "'"));
  }

  public static int id(String name) {
    return skill(name).id();
  }
}
