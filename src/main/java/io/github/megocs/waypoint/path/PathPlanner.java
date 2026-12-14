package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.gap.Effort;
import io.github.megocs.waypoint.gap.EffortEstimator;
import io.github.megocs.waypoint.gap.SkillLevels;
import io.github.megocs.waypoint.goal.Prerequisites;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.learner.Learner;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Decides which steps close a learner's gap and in which order. Pure computation: the same profile
 * and requirements always give the same plan, with or without an LLM.
 *
 * <p>Every missing level of every required skill becomes one step. A step waits for the level below
 * it in the same skill and for the required level of its parent skill, which gives a partial order;
 * among the steps that are ready, lower levels and foundations come first, so the path builds
 * breadth before depth.
 */
@Component
public class PathPlanner {

  private final SkillGraph graph;
  private final EffortEstimator estimator;
  private final StandardGuidance standardGuidance;

  PathPlanner(SkillGraph graph, EffortEstimator estimator, StandardGuidance standardGuidance) {
    this.graph = graph;
    this.estimator = estimator;
    this.standardGuidance = standardGuidance;
  }

  /** Every step still to be taken, in the order to take them. */
  public List<StepDraft> plan(Learner learner) {
    SkillLevels known = SkillLevels.of(learner.statedLevels(), graph);

    Set<StepKey> wanted = new LinkedHashSet<>();
    for (Requirement requirement : learner.requirements()) {
      known
          .levelOf(requirement.skillId())
          .levelsUpTo(requirement.targetLevel())
          .forEach(level -> wanted.add(new StepKey(requirement.skillId(), level)));
    }

    return inDependencyOrder(wanted).stream()
        .map(key -> {
          Skill skill = graph.get(key.skillId());
          Effort effort = estimator.estimate(skill, key.toLevel(), known);
          return new StepDraft(
              skill, key.toLevel(), effort, standardGuidance.forStep(skill, key.toLevel(), effort));
        })
        .toList();
  }

  /** Kahn's algorithm with a priority queue, so ties are broken the same way every time. */
  private List<StepKey> inDependencyOrder(Set<StepKey> steps) {
    Map<StepKey, List<StepKey>> dependents = new HashMap<>();
    Map<StepKey, Integer> unmet = new HashMap<>();
    for (StepKey step : steps) {
      List<StepKey> dependencies = dependenciesOf(step, steps);
      unmet.put(step, dependencies.size());
      dependencies.forEach(
          dependency -> dependents.computeIfAbsent(dependency, k -> new ArrayList<>()).add(step));
    }

    Comparator<StepKey> lowestLevelThenFoundationsFirst =
        Comparator.comparing(StepKey::toLevel)
            .thenComparingInt(step -> graph.depthOf(step.skillId()))
            .thenComparing(
                step -> dependents.getOrDefault(step, List.of()).size(), Comparator.reverseOrder())
            .thenComparing(step -> graph.get(step.skillId()).name(), String.CASE_INSENSITIVE_ORDER)
            .thenComparingInt(StepKey::skillId);

    PriorityQueue<StepKey> ready = new PriorityQueue<>(lowestLevelThenFoundationsFirst);
    unmet.forEach((step, count) -> {
      if (count == 0) {
        ready.add(step);
      }
    });

    List<StepKey> ordered = new ArrayList<>(steps.size());
    while (!ready.isEmpty()) {
      StepKey next = ready.poll();
      ordered.add(next);
      for (StepKey dependent : dependents.getOrDefault(next, List.of())) {
        if (unmet.merge(dependent, -1, Integer::sum) == 0) {
          ready.add(dependent);
        }
      }
    }
    if (ordered.size() != steps.size()) {
      // Unreachable: dependencies only point at lower levels or at ancestors in an acyclic graph.
      throw new IllegalStateException("The steps to plan depend on each other in a cycle");
    }
    return ordered;
  }

  private List<StepKey> dependenciesOf(StepKey step, Set<StepKey> steps) {
    List<StepKey> dependencies = new ArrayList<>(2);

    if (step.toLevel() != Proficiency.BEGINNER) {
      StepKey levelBelow = new StepKey(step.skillId(), step.toLevel().previous());
      if (steps.contains(levelBelow)) {
        dependencies.add(levelBelow);
      }
    }

    // The parent must be at its prerequisite level first. When the plan takes the parent less far
    // than that (the learner set a lower target themselves), wait for as far as it does go.
    graph
        .parentOf(step.skillId())
        .flatMap(
            parent -> highestPlannedLevel(parent, Prerequisites.levelFor(step.toLevel()), steps))
        .ifPresent(dependencies::add);

    return dependencies;
  }

  private static Optional<StepKey> highestPlannedLevel(
      Skill skill, Proficiency atMost, Set<StepKey> steps) {
    return steps.stream()
        .filter(step -> step.skillId() == skill.id() && atMost.isAtLeast(step.toLevel()))
        .max(Comparator.comparing(StepKey::toLevel));
  }
}
