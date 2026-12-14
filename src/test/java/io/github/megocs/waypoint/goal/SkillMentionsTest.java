package io.github.megocs.waypoint.goal;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraphs;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SkillMentionsTest {

  @ParameterizedTest
  @CsvSource({
    "java, I write java daily",
    "java, 'Java, then Kotlin'",
    "java, I want to learn Java.",
    "java, (java)",
    "c, embedded C for sensors",
    "c#, moving from C#/.NET to Go",
    "c++, modern C++!",
    ".net, the .NET platform",
    "node.js, APIs on Node.js.",
    "spring boot, learn Spring Boot 4",
    "python, Python3 scripting",
    "python, python3.12",
    "java, upgrade to Java17+",
    "html, HTML+CSS+JS",
    "css, HTML+CSS+JS",
    "js, HTML+CSS+JS",
  })
  void findsAWholeTermWhateverSurroundsIt(String phrase, String text) {
    assertThat(SkillMentions.containsPhrase(text.toLowerCase(Locale.ROOT), phrase)).isTrue();
  }

  @ParameterizedTest
  @CsvSource({
    "java, javascript",
    "c, c#",
    "c, c++",
    "c, objective-cpp",
    "sql, mysql",
    "node, node.js",
    "js, next.js",
    "js, json",
    ".net, asp.network",
    "git, github",
    "java, java2d",
    "react, react native",
    "native, react-native",
  })
  void doesNotFindATermInsideALongerOne(String phrase, String text) {
    assertThat(SkillMentions.containsPhrase(text, phrase)).isFalse();
  }

  @ParameterizedTest
  @CsvSource({
    "js, JavaScript",
    "ts, TypeScript",
    "react, React.js",
    "vue, Vue.js",
    "node, Node.js",
    "nextjs, Next.js",
    "react-native, React Native",
    "nestjs, Nest.js",
    "express, Express.js",
    "postgres, PostgreSQL",
    "k8s, Kubernetes",
    "go lang, Golang",
    "csharp, C#",
    "dotnet, .NET",
    "asp.net, .NET",
    "asp.net core, .NET Core",
    "rest apis, REST API",
    "restful apis, REST API",
    "apis, API",
    "gcp, Google Cloud",
    "spring, Spring Boot",
    "tailwindcss, Tailwind",
    "sql server, MSSQL",
    "llms, AI Engineering",
    "test automation, Automation Testing",
    "power bi, Microsoft Power BI",
  })
  void everydayAliasesNameTheSkillOfTheGraph(String alias, String skill) {
    assertThat(namesIn("Get better at " + alias)).contains(skill);
  }

  @Test
  void everySkillIsFoundByItsOwnNameUnlessItIsAnEverydayWord() {
    List<String> missed =
        SkillGraphs.REAL.all().stream()
            .filter(skill -> !SkillMentions.in(skill.name(), SkillGraphs.REAL).contains(skill))
            .map(Skill::name)
            .toList();

    assertThat(missed).containsExactlyInAnyOrder("Design", "Mobile");
  }

  @Test
  void collectsEverySkillNamedInASentence() {
    assertThat(namesIn("From C# and SQL Server to Java, with Docker on AWS."))
        .containsExactlyInAnyOrder("C#", "SQL", "MSSQL", "Java", "Docker", "AWS");
  }

  @Test
  void namingAJavaScriptRuntimeDoesNotCountAsNamingJavaScript() {
    assertThat(namesIn("Build services on Node.js and Next.js"))
        .containsExactlyInAnyOrder("Node.js", "Next.js");
  }

  @Test
  void reactNativeIsNotReact() {
    assertThat(namesIn("Build apps with React Native")).containsExactly("React Native");
    assertThat(namesIn("Go from React to React Native"))
        .containsExactlyInAnyOrder("React.js", "React Native");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "Lead a design team", "Make my portfolio work on mobile phones"})
  void textWithoutSkillNamesMentionsNothing(String text) {
    assertThat(namesIn(text)).isEmpty();
  }

  private static List<String> namesIn(String text) {
    return SkillMentions.in(text, SkillGraphs.REAL).stream().map(Skill::name).toList();
  }
}
