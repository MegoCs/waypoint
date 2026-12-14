package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** What the service offers next to its API: documentation and health. */
@ApiTest
class ServiceEndpointsTest {

  @Autowired private MockMvcTester mvc;

  @Test
  void openApiDocumentDescribesTheApi() {
    assertThat(mvc.get().uri("/v3/api-docs"))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying("$.info.title", it -> assertThat(it).isEqualTo("Waypoint API"))
        .hasPath("$.paths['/api/v1/skills'].get")
        .hasPath("$.paths['/api/v1/learners'].post.responses['201']")
        .hasPath("$.paths['/api/v1/learners/{learnerId}/goal'].put")
        .hasPath("$.paths['/api/v1/learners/{learnerId}/path/tailoring'].post");
  }

  @Test
  void openApiDocumentKeepsSkillsAndProfileSkillsApart() {
    assertThat(mvc.get().uri("/v3/api-docs"))
        .bodyJson()
        .hasPath("$.components.schemas.SkillView.properties.parentId")
        .hasPath("$.components.schemas.ProfileSkillView.properties.yearsOfExperience");
  }

  @Test
  void openApiOperationsHaveReadableIds() {
    assertThat(mvc.get().uri("/v3/api-docs"))
        .bodyJson()
        .extractingPath("$.paths[*][*].operationId")
        .asArray()
        .isNotEmpty()
        .allSatisfy(id -> assertThat((String) id).matches("[a-zA-Z]+"));
  }

  @Test
  void swaggerUiIsServedAtDocs() {
    assertThat(mvc.get().uri("/docs")).hasStatus3xxRedirection();
  }

  @Test
  void healthIsUp() {
    assertThat(mvc.get().uri("/actuator/health"))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.status")
        .isEqualTo("UP");
  }
}
