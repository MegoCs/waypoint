package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.skill.SkillGraph;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/learners/{learnerId}/path")
@Tag(name = "Path")
class PathController {

  private final PathService paths;
  private final SkillGraph graph;

  PathController(PathService paths, SkillGraph graph) {
    this.paths = paths;
    this.graph = graph;
  }

  @PostMapping
  @Operation(
      summary = "Create the path, or replan it, then tailor the next steps",
      description =
          "Planning is deterministic. Tailoring asks the LLM coach and may take several seconds;"
              + " when it is unavailable the steps keep standard guidance and notice says so."
              + " With tailor=false the coach is not asked and the answer is immediate; call"
              + " /path/tailoring afterwards.")
  PathView generatePath(
      @PathVariable UUID learnerId, @RequestParam(defaultValue = "true") boolean tailor) {
    return view(paths.generate(learnerId, tailor));
  }

  @GetMapping
  @Operation(summary = "The path with progress, the next step and recent changes")
  PathView getPath(@PathVariable UUID learnerId) {
    return view(paths.get(learnerId));
  }

  @PostMapping("/steps/{stepId}/completion")
  @Operation(
      summary = "Mark a step as done",
      description = "Idempotent. Raises the learner's level in that skill and replans the path.")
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
