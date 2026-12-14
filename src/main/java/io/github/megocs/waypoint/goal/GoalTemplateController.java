package io.github.megocs.waypoint.goal;

import io.github.megocs.waypoint.skill.Proficiency;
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

  private final List<TemplateView> templates;

  GoalTemplateController(GoalCatalog catalog, SkillGraph graph) {
    this.templates =
        catalog.all().stream().map(template -> TemplateView.of(template, graph)).toList();
  }

  record TemplateView(
      String id, GoalKind kind, String title, String description, List<SkillTargetView> skills) {

    static TemplateView of(GoalTemplate template, SkillGraph graph) {
      return new TemplateView(
          template.id(),
          template.kind(),
          template.title(),
          template.description(),
          template.skills().stream()
              .map(target ->
                  new SkillTargetView(
                      target.skillId(), graph.get(target.skillId()).name(), target.level()))
              .toList());
    }
  }

  record SkillTargetView(int skillId, String skillName, Proficiency level) {}

  @GetMapping
  @Operation(summary = "Ready-made goals that can be applied without an LLM")
  List<TemplateView> listGoalTemplates() {
    return templates;
  }
}
