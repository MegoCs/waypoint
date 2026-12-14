package io.github.megocs.waypoint.gap;

import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.learner.GoalRequiredException;
import io.github.megocs.waypoint.learner.Learner;
import io.github.megocs.waypoint.learner.LearnerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/learners/{learnerId}/gap")
@Tag(name = "Gap analysis")
class GapController {

  private final LearnerService learners;
  private final GapAnalyzer analyzer;

  GapController(LearnerService learners, GapAnalyzer analyzer) {
    this.learners = learners;
    this.analyzer = analyzer;
  }

  @GetMapping
  @Operation(summary = "Compare what the goal requires with what the learner knows")
  GapView getGap(@PathVariable UUID learnerId) {
    return view(learners.get(learnerId));
  }

  @PutMapping("/skills/{skillId}")
  @Operation(
      summary = "Add a skill to what the goal requires or change its target level",
      description = "An existing learning path is replanned in the same request.")
  GapView requireSkill(
      @PathVariable UUID learnerId,
      @PathVariable int skillId,
      @Valid @RequestBody RequireSkillRequest request) {
    return view(learners.requireSkill(learnerId, skillId, request.targetLevel()));
  }

  @DeleteMapping("/skills/{skillId}")
  @Operation(
      summary = "Remove a skill from what the goal requires",
      description = "An existing learning path is replanned in the same request.")
  GapView waiveSkill(@PathVariable UUID learnerId, @PathVariable int skillId) {
    return view(learners.waiveSkill(learnerId, skillId));
  }

  private GapView view(Learner learner) {
    Goal goal = learner.goal().orElseThrow(GoalRequiredException::new);
    return GapView.of(goal.title(), analyzer.analyze(learner));
  }
}
