package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.GoalKind;
import io.github.megocs.waypoint.goal.GoalTemplate;
import io.github.megocs.waypoint.goal.Prerequisites;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.goal.RequirementOrigin;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraphs;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Builds learners by skill name. Requirements are taken literally; only {@link #aimsFor} applies
 * the foundation rule, as the service does.
 */
public final class LearnerFixture {

  public static final Instant REGISTERED_AT = Instant.parse("2026-12-14T08:30:00Z");

  private static final Goal GOAL = new Goal(GoalKind.ROLE, "The next job", "");
  private static final GoalAnalysis ANALYSIS =
      new GoalAnalysis(GoalAnalysis.Source.RULES, "What the next job takes", null);

  private final Learner learner = Learner.register(UUID.randomUUID(), "Ada", 6, REGISTERED_AT);
  private final List<Requirement> requirements = new ArrayList<>();
  private Goal goal = GOAL;

  private LearnerFixture() {}

  public static LearnerFixture learner() {
    return new LearnerFixture();
  }

  public LearnerFixture knows(String skill, Proficiency level) {
    learner.rate(new LearnerSkill(SkillGraphs.id(skill), level, BigDecimal.ONE));
    return this;
  }

  public LearnerFixture needs(String skill, Proficiency level) {
    requirements.add(
        new Requirement(SkillGraphs.id(skill), level, RequirementOrigin.MANUAL, "Added by you"));
    return this;
  }

  public LearnerFixture aimsFor(GoalTemplate template) {
    goal = template.toGoal();
    requirements.addAll(
        Prerequisites.expand(
            template.toRequirements(RequirementOrigin.TEMPLATE), SkillGraphs.REAL));
    return this;
  }

  public Learner build() {
    learner.pursue(goal, ANALYSIS, requirements);
    return learner;
  }
}
