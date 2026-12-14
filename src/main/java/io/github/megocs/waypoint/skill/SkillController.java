package io.github.megocs.waypoint.skill;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/skills")
@Tag(name = "Reference data")
class SkillController {

  private final List<SkillView> skills;

  SkillController(SkillGraph graph) {
    this.skills =
        graph.all().stream()
            .sorted(Comparator.comparing(Skill::name, String.CASE_INSENSITIVE_ORDER))
            .map(skill -> new SkillView(skill.id(), skill.name(), skill.parentId()))
            .toList();
  }

  record SkillView(int id, String name, @Nullable Integer parentId) {}

  @GetMapping
  @Operation(summary = "The skill graph, sorted by name")
  List<SkillView> listSkills() {
    return skills;
  }
}
