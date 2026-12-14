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
import java.util.Set;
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

  /**
   * How many keywords of a template a free-text goal must contain for the template to be chosen.
   * One is enough when the goal is of the template's kind and the keyword is not one of the {@link
   * #EVERYDAY_WORDS}, so that a plain "DevOps Engineer" finds its template.
   */
  private static final int MIN_KEYWORD_HITS = 2;

  /** Keywords that are as common outside software, so one alone says little: "estate agent". */
  private static final Set<String> EVERYDAY_WORDS =
      Set.of(
          "agent",
          "agents",
          "assistant",
          "documents",
          "launch",
          "mobile",
          "native",
          "pipeline",
          "pipelines",
          "product",
          "quality",
          "stack",
          "startup",
          "subscription",
          "ui");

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
    List<Match> ranked =
        templates.stream()
            .map(template -> Match.of(template, goal.kind(), text))
            .filter(Match::isConvincing)
            .sorted(Comparator.comparingInt(Match::score).reversed())
            .toList();
    if (ranked.isEmpty() || (ranked.size() > 1 && ranked.get(0).score() == ranked.get(1).score())) {
      return Optional.empty();
    }
    return Optional.of(ranked.getFirst().template());
  }

  /** The keywords of a template that a goal contains, and whether the goal is of its kind. */
  private record Match(GoalTemplate template, List<String> keywords, boolean sameKind) {

    static Match of(GoalTemplate template, GoalKind kind, String lowerCaseText) {
      List<String> found =
          template.keywords().stream()
              .filter(keyword -> SkillMentions.containsPhrase(lowerCaseText, keyword))
              .toList();
      return new Match(template, found, template.kind() == kind);
    }

    boolean isConvincing() {
      return keywords.size() >= MIN_KEYWORD_HITS
          || (sameKind && keywords.stream().anyMatch(keyword -> !EVERYDAY_WORDS.contains(keyword)));
    }

    /** The kind breaks ties between templates that share keywords. */
    int score() {
      return sameKind ? keywords.size() + 1 : keywords.size();
    }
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
