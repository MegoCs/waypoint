package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.list;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@ApiTest
class ReferenceDataApiTest {

  @Autowired private ApiClient api;

  @Test
  void skillsAreSortedByNameAndPointToTheirParent() {
    assertThat(api.get("/skills"))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying(
            "$[*].name",
            it ->
                assertThat(it)
                    .asInstanceOf(list(String.class))
                    .hasSize(100)
                    .isSortedAccordingTo(String.CASE_INSENSITIVE_ORDER))
        .hasPathSatisfying(
            "$[?(@.name == 'Spring Boot')]",
            it ->
                assertThat(it)
                    .asArray()
                    .containsExactly(Map.of("id", 80, "name", "Spring Boot", "parentId", 56)))
        .hasPathSatisfying(
            "$[?(@.name == 'Java')].parentId",
            it -> assertThat(it).asArray().containsExactly((Object) null));
  }

  @Test
  void goalTemplatesNameTheSkillsTheyRequire() {
    assertThat(api.get("/goal-templates"))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying(
            "$[0]",
            it ->
                assertThat(it)
                    .asMap()
                    .containsOnlyKeys("id", "kind", "title", "description", "skills")
                    .containsEntry("id", "backend-java")
                    .containsEntry("kind", "ROLE"))
        .hasPathSatisfying(
            "$[0].skills[0]",
            it ->
                assertThat(it)
                    .isEqualTo(Map.of("skillId", 56, "skillName", "Java", "level", "ADVANCED")));
  }
}
