package io.github.megocs.waypoint.goal;

import static io.github.megocs.waypoint.goal.RequirementOrigin.MANUAL;
import static io.github.megocs.waypoint.goal.RequirementOrigin.PREREQUISITE;
import static io.github.megocs.waypoint.skill.Proficiency.ADVANCED;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static io.github.megocs.waypoint.skill.SkillGraphs.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.tuple;

import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraphs;
import io.github.megocs.waypoint.skill.UnknownSkillException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PrerequisitesTest {

  @ParameterizedTest
  @CsvSource({
    "BEGINNER, BEGINNER",
    "INTERMEDIATE, BEGINNER",
    "ADVANCED, INTERMEDIATE",
    "EXPERT, INTERMEDIATE",
  })
  void aParentIsNeededOneLevelLowerWithinBeginnerAndIntermediate(
      Proficiency child, Proficiency parent) {
    assertThat(Prerequisites.levelFor(child)).isEqualTo(parent);
  }

  @Test
  void aSkillThatIsNotWantedHasNoPrerequisite() {
    assertThatIllegalArgumentException().isThrownBy(() -> Prerequisites.levelFor(Proficiency.NONE));
  }

  @Test
  void everyAncestorIsAddedWithAReasonNamingTheSkillThatNeedsIt() {
    List<Requirement> expanded = expand(wanted("Angular", ADVANCED));

    assertThat(expanded)
        .extracting(Requirement::skillId, Requirement::targetLevel, Requirement::origin)
        .containsExactlyInAnyOrder(
            tuple(id("Angular"), ADVANCED, MANUAL),
            tuple(id("TypeScript"), INTERMEDIATE, PREREQUISITE),
            tuple(id("JavaScript"), BEGINNER, PREREQUISITE));
    assertThat(expanded)
        .filteredOn(requirement -> requirement.origin() == PREREQUISITE)
        .extracting(Requirement::rationale)
        .containsOnly("Foundation for Angular");
  }

  @Test
  void skillsWithoutAParentBringNothingAlong() {
    Requirement docker = wanted("Docker", ADVANCED);

    assertThat(expand(docker)).containsExactly(docker);
  }

  @Test
  void anExplicitRequirementIsKeptEvenWhenItIsLowerThanTheFoundationRule() {
    Requirement javaOnPurposeLow = wanted("Java", BEGINNER);

    assertThat(expand(wanted("Spring Boot", ADVANCED), javaOnPurposeLow))
        .contains(javaOnPurposeLow)
        .hasSize(2);
  }

  @Test
  void anExplicitRequirementAboveTheFoundationRuleIsKept() {
    Requirement java = wanted("Java", ADVANCED);

    assertThat(expand(java, wanted("Spring Boot", INTERMEDIATE))).contains(java).hasSize(2);
  }

  @Test
  void theStrongestNeedForASharedFoundationWinsInEitherOrder() {
    Requirement react = wanted("React.js", INTERMEDIATE);
    Requirement vue = wanted("Vue.js", ADVANCED);
    var strongest =
        new Requirement(id("JavaScript"), INTERMEDIATE, PREREQUISITE, "Foundation for Vue.js");

    assertThat(expand(react, vue)).contains(strongest).hasSize(3);
    assertThat(expand(vue, react)).contains(strongest).hasSize(3);
  }

  @Test
  void expandingTwiceAddsNothingNew() {
    List<Requirement> once = expand(wanted("Angular", ADVANCED), wanted("Next.js", INTERMEDIATE));

    assertThat(Prerequisites.expand(once, SkillGraphs.REAL)).isEqualTo(once);
  }

  @Test
  void aSkillOutsideTheGraphIsRejected() {
    assertThatExceptionOfType(UnknownSkillException.class)
        .isThrownBy(() -> expand(new Requirement(-1, BEGINNER, MANUAL, null)));
  }

  private static Requirement wanted(String skill, Proficiency level) {
    return new Requirement(id(skill), level, MANUAL, "Added by you");
  }

  private static List<Requirement> expand(Requirement... requirements) {
    return Prerequisites.expand(List.of(requirements), SkillGraphs.REAL);
  }
}
