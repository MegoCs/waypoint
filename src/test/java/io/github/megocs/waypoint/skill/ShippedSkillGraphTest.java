package io.github.megocs.waypoint.skill;

import static io.github.megocs.waypoint.skill.SkillGraphs.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * What planning relies on in {@code data/skills.json}. If the reference data is ever replaced, a
 * failure here says which assumption no longer holds.
 */
class ShippedSkillGraphTest {

  private final SkillGraph graph = SkillGraphs.REAL;

  @Test
  void namesAreUniqueSoTheyCanStandInForIds() {
    assertThat(graph.all())
        .extracting(skill -> skill.name().toLowerCase(Locale.ROOT))
        .doesNotHaveDuplicates();
  }

  @ParameterizedTest
  @CsvSource({
    "Spring Boot, Java",
    "PostgreSQL, SQL",
    "C#, .NET",
    "Angular, TypeScript",
    "TypeScript, JavaScript",
    "Next.js, Node.js",
    "Kotlin, Android",
  })
  void skillsBuildOnTheirParent(String child, String parent) {
    assertThat(graph.parentOf(id(child))).map(Skill::name).contains(parent);
  }

  @Test
  void foundationsCanBeMoreThanOneLevelDeep() {
    assertThat(graph.ancestorsOf(id("Angular")))
        .extracting(Skill::name)
        .containsExactly("TypeScript", "JavaScript");
  }

  @Test
  void databasesAreSiblingsSoKnowingOneHelpsWithTheNext() {
    assertThat(graph.siblingsOf(id("PostgreSQL")))
        .extracting(Skill::name)
        .contains("MySQL", "MSSQL", "Oracle", "SQLite")
        .doesNotContain("PostgreSQL", "MongoDB");
  }
}
