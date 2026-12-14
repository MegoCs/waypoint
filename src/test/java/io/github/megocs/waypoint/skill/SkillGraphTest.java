package io.github.megocs.waypoint.skill;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.api.Test;

class SkillGraphTest {

  private static final Skill WEB = new Skill(1, "Web", null);
  private static final Skill STYLING = new Skill(2, "Styling", 1);
  private static final Skill MARKUP = new Skill(3, "Markup", 1);
  private static final Skill GRID = new Skill(4, "Grid", 2);
  private static final Skill BAKING = new Skill(5, "Baking", null);

  /** Children come before their parents, as they do in places in the shipped file. */
  private final SkillGraph graph = SkillGraph.of(List.of(GRID, STYLING, MARKUP, BAKING, WEB));

  @Test
  void rejectsDuplicateIds() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> SkillGraph.of(List.of(WEB, new Skill(1, "Also web", null))))
        .withMessageContaining("Duplicate skill id 1");
  }

  @Test
  void rejectsAParentThatDoesNotExist() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> SkillGraph.of(List.of(WEB, new Skill(2, "Orphan", 99))))
        .withMessageContaining("Orphan")
        .withMessageContaining("99");
  }

  @Test
  void rejectsCyclesOfAnyLength() {
    var selfParent = List.of(new Skill(1, "Ouroboros", 1));
    var triangle = List.of(new Skill(1, "A", 2), new Skill(2, "B", 3), new Skill(3, "C", 1));

    assertThatIllegalArgumentException()
        .isThrownBy(() -> SkillGraph.of(selfParent))
        .withMessageContaining("its own ancestor");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> SkillGraph.of(triangle))
        .withMessageContaining("its own ancestor");
  }

  @Test
  void ancestorsRunFromTheDirectParentToTheRoot() {
    assertThat(graph.ancestorsOf(GRID.id())).containsExactly(STYLING, WEB);
    assertThat(graph.ancestorsOf(WEB.id())).isEmpty();
    assertThat(graph.depthOf(GRID.id())).isEqualTo(2);
    assertThat(graph.depthOf(WEB.id())).isZero();
  }

  @Test
  void descendantsIncludeEveryLevelBelowButNotTheSkillItself() {
    assertThat(graph.descendantsOf(WEB.id())).containsExactlyInAnyOrder(STYLING, MARKUP, GRID);
    assertThat(graph.descendantsOf(GRID.id())).isEmpty();
  }

  @Test
  void siblingsShareAParentAndRootsHaveNone() {
    assertThat(graph.siblingsOf(STYLING.id())).containsExactly(MARKUP);
    assertThat(graph.siblingsOf(GRID.id())).isEmpty();
    assertThat(graph.siblingsOf(WEB.id())).isEmpty();
  }

  @Test
  void onlySkillsThatOthersBuildOnAreFoundations() {
    assertThat(graph.isFoundation(STYLING.id())).isTrue();
    assertThat(graph.isFoundation(GRID.id())).isFalse();
    assertThat(graph.isFoundation(BAKING.id())).isFalse();
  }

  @Test
  void namesAreFoundWhateverTheirCaseAndSurroundingSpace() {
    assertThat(graph.findByName("  sTYLing ")).contains(STYLING);
    assertThat(graph.findByName("Style")).isEmpty();
  }

  @Test
  void askingForAnUnknownIdNamesTheId() {
    assertThatExceptionOfType(UnknownSkillException.class)
        .isThrownBy(() -> graph.get(404))
        .satisfies(thrown -> assertThat(thrown.skillId()).isEqualTo(404));
    assertThatExceptionOfType(UnknownSkillException.class).isThrownBy(() -> graph.siblingsOf(404));
  }
}
