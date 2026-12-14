package io.github.megocs.waypoint.goal;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.util.List;

record GoalTemplateView(
    String id, GoalKind kind, String title, String description, List<TemplateSkillView> skills) {

  record TemplateSkillView(int skillId, String skillName, Proficiency level) {}

  static GoalTemplateView of(GoalTemplate template, SkillGraph graph) {
    List<TemplateSkillView> skills =
        template.skills().stream()
            .map(target ->
                new TemplateSkillView(
                    target.skillId(), graph.get(target.skillId()).name(), target.level()))
            .toList();
    return new GoalTemplateView(
        template.id(), template.kind(), template.title(), template.description(), skills);
  }
}
