package io.github.megocs.waypoint.skill;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Comparator;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/skills")
@Tag(name = "Reference data")
class SkillController {

  private final SkillGraph graph;

  SkillController(SkillGraph graph) {
    this.graph = graph;
  }

  @GetMapping
  @Operation(summary = "List every skill of the skill graph")
  List<SkillView> listSkills() {
    return graph.all().stream()
        .sorted(Comparator.comparing(Skill::name, String.CASE_INSENSITIVE_ORDER))
        .map(SkillView::of)
        .toList();
  }
}
