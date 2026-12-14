package io.github.megocs.waypoint.gap;

import io.github.megocs.waypoint.learner.Learner;
import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/** Compares what a goal requires with what the learner knows. Pure computation, no I/O. */
@Component
public class GapAnalyzer {

  private static final Comparator<GapItem> OPEN_GAPS_FIRST =
      Comparator.comparing(GapItem::status)
          .thenComparing(item -> item.skill().name(), String.CASE_INSENSITIVE_ORDER);

  private final SkillGraph graph;
  private final EffortEstimator estimator;

  GapAnalyzer(SkillGraph graph, EffortEstimator estimator) {
    this.graph = graph;
    this.estimator = estimator;
  }

  public GapAnalysis analyze(Learner learner) {
    SkillLevels known = SkillLevels.of(learner.statedLevels(), graph);
    List<GapItem> items =
        learner.requirements().stream()
            .map(requirement -> {
              Skill skill = graph.get(requirement.skillId());
              SkillLevels.Known current = known.of(skill.id());
              int hours =
                  current.level().levelsUpTo(requirement.targetLevel()).stream()
                      .mapToInt(level -> estimator.estimate(skill, level, known).estimatedHours())
                      .sum();
              return new GapItem(skill, requirement, current, hours);
            })
            .sorted(OPEN_GAPS_FIRST)
            .toList();
    return new GapAnalysis(items);
  }
}
