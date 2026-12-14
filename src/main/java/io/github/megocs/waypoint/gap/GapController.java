package io.github.megocs.waypoint.gap;

import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.RequirementOrigin;
import io.github.megocs.waypoint.learner.GoalRequiredException;
import io.github.megocs.waypoint.learner.Learner;
import io.github.megocs.waypoint.learner.LearnerService;
import io.github.megocs.waypoint.skill.LearnableLevel;
import io.github.megocs.waypoint.skill.Proficiency;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/learners/{learnerId}/gap")
@Tag(name = "Gap")
class GapController {

  private final LearnerService learners;
  private final GapAnalyzer analyzer;

  GapController(LearnerService learners, GapAnalyzer analyzer) {
    this.learners = learners;
    this.analyzer = analyzer;
  }

  record RequireSkillRequest(@NotNull @LearnableLevel Proficiency targetLevel) {}

  record GapView(String goalTitle, GapSummaryView summary, List<GapItemView> items) {

    record GapSummaryView(long missing, long partial, long met, int totalHours) {}

    record GapItemView(
        int skillId,
        String skillName,
        Proficiency currentLevel,
        @Nullable InferredFromView inferredFrom,
        Proficiency targetLevel,
        GapItem.Status status,
        RequirementOrigin origin,
        @Nullable String rationale,
        int estimatedHours) {

      static GapItemView of(GapItem item) {
        var inferredFrom = item.known().inferredFrom();
        return new GapItemView(
            item.skill().id(),
            item.skill().name(),
            item.known().level(),
            inferredFrom == null
                ? null
                : new InferredFromView(inferredFrom.id(), inferredFrom.name()),
            item.requirement().targetLevel(),
            item.status(),
            item.requirement().origin(),
            item.requirement().rationale(),
            item.estimatedHours());
      }
    }

    record InferredFromView(int skillId, String skillName) {}

    static GapView of(Goal goal, GapAnalysis analysis) {
      return new GapView(
          goal.title(),
          new GapSummaryView(
              analysis.count(GapItem.Status.MISSING),
              analysis.count(GapItem.Status.PARTIAL),
              analysis.count(GapItem.Status.MET),
              analysis.totalHours()),
          analysis.items().stream().map(GapItemView::of).toList());
    }
  }

  @GetMapping
  @Operation(summary = "The gap between the learner's skills and their goal, open gaps first")
  GapView getGap(@PathVariable UUID learnerId) {
    return view(learners.get(learnerId));
  }

  @PutMapping("/skills/{skillId}")
  @Operation(summary = "Add a skill to the goal's requirements or change its target level")
  GapView requireSkill(
      @PathVariable UUID learnerId,
      @PathVariable int skillId,
      @Valid @RequestBody RequireSkillRequest request) {
    return view(learners.requireSkill(learnerId, skillId, request.targetLevel()));
  }

  @DeleteMapping("/skills/{skillId}")
  @Operation(summary = "Remove a skill from the goal's requirements")
  GapView waiveSkill(@PathVariable UUID learnerId, @PathVariable int skillId) {
    return view(learners.waiveSkill(learnerId, skillId));
  }

  private GapView view(Learner learner) {
    Goal goal = learner.goal().orElseThrow(GoalRequiredException::new);
    return GapView.of(goal, analyzer.analyze(learner));
  }
}
