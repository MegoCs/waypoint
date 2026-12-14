package io.github.megocs.waypoint.goal;

import io.github.megocs.waypoint.skill.SkillGraphs;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

/** The goal templates the service ships with, resolved against the shipped skill graph. */
public final class GoalCatalogs {

  /** Immutable, so every test can share it. */
  public static final GoalCatalog REAL =
      new GoalCatalog(
          new ClassPathResource("data/goal-templates.json"), new JsonMapper(), SkillGraphs.REAL);

  private GoalCatalogs() {}
}
