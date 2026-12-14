package io.github.megocs.waypoint.goal;

import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Finds skills of the graph that a piece of free text names, by name or by a common alias. */
final class SkillMentions {

  /** Everyday spellings of skills whose graph name people rarely type in full. */
  private static final Map<String, List<String>> ALIASES =
      Map.ofEntries(
          Map.entry("JavaScript", List.of("js")),
          Map.entry("TypeScript", List.of("ts")),
          Map.entry("React.js", List.of("react", "reactjs")),
          Map.entry("Vue.js", List.of("vue", "vuejs")),
          Map.entry("Node.js", List.of("node", "nodejs")),
          Map.entry("Next.js", List.of("nextjs")),
          Map.entry("Nest.js", List.of("nestjs")),
          Map.entry("Express.js", List.of("express", "expressjs")),
          Map.entry("PostgreSQL", List.of("postgres")),
          Map.entry("Kubernetes", List.of("k8s")),
          Map.entry("Golang", List.of("go lang")),
          Map.entry("C#", List.of("csharp", "c sharp")),
          Map.entry(".NET", List.of("dotnet", "asp.net")),
          Map.entry(".NET Core", List.of("asp.net core")),
          Map.entry("API", List.of("apis")),
          Map.entry("REST API", List.of("rest apis", "restful api", "restful apis")),
          Map.entry("React Native", List.of("react-native", "reactnative")),
          Map.entry("Google Cloud", List.of("gcp")),
          Map.entry("Spring Boot", List.of("spring")),
          Map.entry("Tailwind", List.of("tailwindcss", "tailwind css")),
          Map.entry("MSSQL", List.of("sql server")),
          Map.entry("AI Engineering", List.of("llm", "llms", "genai")),
          Map.entry("Automation Testing", List.of("test automation")),
          Map.entry("Microsoft Power BI", List.of("power bi", "powerbi")));

  /** Graph names that are also ordinary English words; matching them would add noise. */
  private static final Set<String> TOO_GENERIC = Set.of("design", "mobile");

  /** A name whose parts mean something else: React Native is neither React nor "native". */
  private static final Pattern REACT_NATIVE = Pattern.compile("react[ -]?native");

  private SkillMentions() {}

  static Set<Skill> in(String text, SkillGraph graph) {
    String lowerCaseText = text.toLowerCase(Locale.ROOT);
    Set<Skill> mentioned = new LinkedHashSet<>();
    for (Skill skill : graph.all()) {
      String name = skill.name().toLowerCase(Locale.ROOT);
      boolean named = !TOO_GENERIC.contains(name) && containsPhrase(lowerCaseText, name);
      boolean aliased =
          ALIASES.getOrDefault(skill.name(), List.of()).stream()
              .anyMatch(alias -> containsPhrase(lowerCaseText, alias));
      if (named || aliased) {
        mentioned.add(skill);
      }
    }
    return mentioned;
  }

  /**
   * Whether {@code phrase} occurs in {@code lowerCaseText} as a whole term, optionally with a
   * version number attached ("python3").
   *
   * <p>A term does not start inside a word or after a dot in one, so "js" is not found in
   * "node.js". It does not end before a letter, {@code #}, or a dot or {@code +} that belongs to
   * the word, so "java" is not found in "javascript" and "c" is found in neither "c#" nor "c++",
   * while each part of "html+css" is found.
   */
  static boolean containsPhrase(String lowerCaseText, String phrase) {
    String term = phrase.toLowerCase(Locale.ROOT);
    String text =
        REACT_NATIVE.matcher(term).matches()
            ? lowerCaseText
            : REACT_NATIVE.matcher(lowerCaseText).replaceAll(" ");
    String start = "(?<![\\p{L}\\p{N}]|[\\p{L}\\p{N}]\\.)";
    String end = "(?!\\p{N}*\\p{L}|#|\\.\\p{L}|\\+(?![\\p{L}\\p{N}]))";
    return Pattern.compile(start + Pattern.quote(term) + end).matcher(text).find();
  }
}
