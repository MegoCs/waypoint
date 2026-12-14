package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.skill.SkillGraph;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/learners/{learnerId}/path")
@Tag(name = "Learning path")
class PathController {

  private final PathService paths;
  private final SkillGraph graph;

  PathController(PathService paths, SkillGraph graph) {
    this.paths = paths;
    this.graph = graph;
  }

  @PostMapping
  @Operation(
      summary = "Create the learning path or replan it",
      description =
          "Planning is deterministic. The LLM coach then tailors the next steps, which may take "
              + "several seconds; when it is unavailable, notice says so and the steps keep their "
              + "standard guidance.")
  PathView generatePath(@PathVariable UUID learnerId) {
    return view(paths.generate(learnerId));
  }

  @GetMapping
  @Operation(summary = "Get the learning path with progress, next step and recent changes")
  PathView getPath(@PathVariable UUID learnerId) {
    return view(paths.get(learnerId));
  }

  @PostMapping("/steps/{stepId}/completion")
  @Operation(
      summary = "Mark a step as done",
      description =
          "Raises the skill in the learner's profile and replans the rest of the path. Repeating "
              + "the request changes nothing.")
  PathView completeStep(@PathVariable UUID learnerId, @PathVariable UUID stepId) {
    return view(paths.completeStep(learnerId, stepId));
  }

  @PostMapping("/tailoring")
  @Operation(
      summary = "Ask the LLM coach to tailor the next steps that still have standard guidance",
      description = "The way to retry after the LLM was unavailable.")
  PathView tailorPath(@PathVariable UUID learnerId) {
    return view(paths.tailor(learnerId));
  }

  private PathView view(PathReport report) {
    return PathView.of(report, graph);
  }
}
