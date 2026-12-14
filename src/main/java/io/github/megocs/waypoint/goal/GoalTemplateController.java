package io.github.megocs.waypoint.goal;

import io.github.megocs.waypoint.skill.SkillGraph;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/goal-templates")
@Tag(name = "Reference data")
class GoalTemplateController {

  private final GoalCatalog catalog;
  private final SkillGraph graph;

  GoalTemplateController(GoalCatalog catalog, SkillGraph graph) {
    this.catalog = catalog;
    this.graph = graph;
  }

  @GetMapping
  @Operation(summary = "List the ready-made goals and the skills they require")
  List<GoalTemplateView> listGoalTemplates() {
    return catalog.all().stream().map(template -> GoalTemplateView.of(template, graph)).toList();
  }
}
