package io.github.megocs.waypoint.goal;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The goal templates shipped with the service. Templates name skills, not ids, so the file stays
 * readable; names are resolved against the skill graph at startup and an unknown name is fatal.
 */
@Component
public class GoalCatalog {

  /** A template must match at least this many keywords to be chosen for a free-text goal. */
  private static final int MIN_KEYWORD_HITS = 2;

  private final List<GoalTemplate> templates;

  GoalCatalog(
      @Value("classpath:data/goal-templates.json") Resource templatesFile,
      JsonMapper jsonMapper,
      SkillGraph graph) {
    try (InputStream in = templatesFile.getInputStream()) {
      List<TemplateEntry> entries = jsonMapper.readValue(in, new TypeReference<>() {});
      this.templates = entries.stream().map(entry -> entry.resolve(graph)).toList();
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read goal templates from " + templatesFile, e);
    }
  }

  public List<GoalTemplate> all() {
    return templates;
  }

  public Optional<GoalTemplate> find(String id) {
    return templates.stream().filter(template -> template.id().equals(id)).findFirst();
  }

  /**
   * The template whose keywords best match a free-text goal. Empty when nothing matches well enough
   * or when two templates tie, because a wrong template is worse than none.
   */
  public Optional<GoalTemplate> bestMatch(Goal goal) {
    String text = goal.text().toLowerCase(Locale.ROOT);
    record Scored(GoalTemplate template, long hits) {}
    List<Scored> ranked =
        templates.stream()
            .map(template -> new Scored(template, keywordHits(template, goal.kind(), text)))
            .filter(scored -> scored.hits() >= MIN_KEYWORD_HITS)
            .sorted(Comparator.comparingLong(Scored::hits).reversed())
            .toList();
    if (ranked.isEmpty() || (ranked.size() > 1 && ranked.get(0).hits() == ranked.get(1).hits())) {
      return Optional.empty();
    }
    return Optional.of(ranked.getFirst().template());
  }

  private static long keywordHits(GoalTemplate template, GoalKind kind, String lowerCaseText) {
    long hits =
        template.keywords().stream()
            .filter(keyword -> SkillMentions.containsPhrase(lowerCaseText, keyword))
            .count();
    // The kind alone never selects a template, but it breaks ties between similar ones.
    return hits > 0 && template.kind() == kind ? hits + 1 : hits;
  }

  private record TemplateEntry(
      String id,
      GoalKind kind,
      String title,
      String description,
      List<String> keywords,
      List<SkillEntry> skills) {

    GoalTemplate resolve(SkillGraph graph) {
      List<GoalTemplate.SkillTarget> targets =
          skills.stream()
              .map(skill ->
                  graph
                      .findByName(skill.name())
                      .map(found -> new GoalTemplate.SkillTarget(found.id(), skill.level()))
                      .orElseThrow(() ->
                          new IllegalStateException(
                              "Goal template '%s' names unknown skill '%s'"
                                  .formatted(id, skill.name()))))
              .toList();
      return new GoalTemplate(id, kind, title, description, keywords, targets);
    }
  }

  private record SkillEntry(String name, Proficiency level) {}
}
