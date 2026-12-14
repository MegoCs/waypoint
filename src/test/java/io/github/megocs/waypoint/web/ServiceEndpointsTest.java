package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
  void openApiDocumentOffersOnlyLevelsThatRequestsMayContain() {
    Object[] levels = {"BEGINNER", "INTERMEDIATE", "ADVANCED", "EXPERT"};

    assertThat(mvc.get().uri("/v3/api-docs"))
        .bodyJson()
        .hasPathSatisfying(
            "$.components.schemas.StatedSkill.properties.level.enum",
            it -> assertThat(it).asArray().containsExactly(levels))
        .hasPathSatisfying(
            "$.components.schemas.RateSkillRequest.properties.level.enum",
            it -> assertThat(it).asArray().containsExactly(levels))
        .hasPathSatisfying(
            "$.components.schemas.RequireSkillRequest.properties.targetLevel.enum",
            it -> assertThat(it).asArray().containsExactly(levels))
        .hasPathSatisfying(
            "$.components.schemas.GapItemView.properties.currentLevel.enum",
            it -> assertThat(it).asArray().contains("NONE"));
  }

  @ParameterizedTest
  @CsvSource({
    "get,    /api/v1/skills,                             200",
    "post,   /api/v1/learners,                           201 400 404 429",
    "get,    /api/v1/learners/{learnerId},               200 400 401 403 404",
    "delete, /api/v1/learners/{learnerId},               204 400 401 403 404 409",
    "put,    /api/v1/learners/{learnerId}/goal,          200 400 401 403 404 409",
    "get,    /api/v1/learners/{learnerId}/gap,           200 400 401 403 404 409",
    "get,    /api/v1/learners/{learnerId}/path,          200 400 401 403 404",
    "post,   /api/v1/learners/{learnerId}/path,          200 400 401 403 404 409"
  })
  void openApiDocumentListsTheAnswersOfEachOperation(String method, String path, String statuses) {
    assertThat(mvc.get().uri("/v3/api-docs"))
        .bodyJson()
        .extractingPath("$.paths['%s'].%s.responses".formatted(path, method))
        .asMap()
        .containsOnlyKeys(statuses.split(" "));
  }

  @Test
  void openApiDocumentGroupsOperationsInTheOrderOfTheJourney() {
    assertThat(mvc.get().uri("/v3/api-docs"))
        .bodyJson()
        .extractingPath("$.tags[*].name")
        .asArray()
        .containsExactly("Reference data", "Learners", "Gap", "Path", "Agent");
  }

  @Test
  void openApiDocumentDescribesAGoalAsEitherOfItsForms() {
    assertThat(mvc.get().uri("/v3/api-docs"))
        .bodyJson()
        .doesNotHavePath("$.components.schemas.SetGoalRequest.properties")
        .extractingPath("$.components.schemas.SetGoalRequest.oneOf[*]['$ref']")
        .asArray()
        .containsExactly("#/components/schemas/FreeTextGoal", "#/components/schemas/TemplateGoal");
  }

  @Test
  void openApiDocumentDefinesTheProblemDetailOnce() {
    assertThat(mvc.get().uri("/v3/api-docs"))
        .bodyJson()
        .hasPathSatisfying(
            "$.paths['/api/v1/learners'].post.responses['400']",
            it -> assertThat(it).isEqualTo(Map.of("$ref", "#/components/responses/BadRequest")))
        .hasPathSatisfying(
            "$.components.responses.BadRequest.content['application/problem+json'].schema",
            it -> assertThat(it).isEqualTo(Map.of("$ref", "#/components/schemas/Problem")))
        .hasPathSatisfying(
            "$.components.schemas.Problem.properties",
            it ->
                assertThat(it)
                    .asMap()
                    .containsOnlyKeys("type", "title", "status", "detail", "instance", "errors"))
        .hasPath("$.components.schemas.FieldViolation.properties.field");
  }

  @Test
  void openApiDocumentAsksForTheAccessKeyOnlyWhereItIsNeeded() {
    assertThat(mvc.get().uri("/v3/api-docs"))
        .bodyJson()
        .hasPathSatisfying(
            "$.components.securitySchemes.accessKey",
            it ->
                assertThat(it)
                    .asMap()
                    .containsEntry("type", "http")
                    .containsEntry("scheme", "bearer"))
        .hasPathSatisfying(
            "$.paths['/api/v1/learners/{learnerId}'].get.security",
            it -> assertThat(it).isEqualTo(List.of(Map.of("accessKey", List.of()))))
        .hasPathSatisfying(
            "$.paths['/api/v1/learners/{learnerId}/path'].post.security",
            it -> assertThat(it).isEqualTo(List.of(Map.of("accessKey", List.of()))))
        .hasPath("$.components.responses.Unauthorized.headers['WWW-Authenticate']")
        .hasPath("$.components.responses.TooManyRequests.headers['Retry-After']")
        .doesNotHavePath("$.paths['/api/v1/learners'].post.security")
        .doesNotHavePath("$.paths['/api/v1/skills'].get.security");
  }

  @Test
  void openApiDocumentDescribesTheAnswerToARegistration() {
    assertThat(mvc.get().uri("/v3/api-docs"))
        .bodyJson()
        .hasPathSatisfying(
            "$.components.schemas.RegisteredLearnerView.properties.accessKey.type",
            it -> assertThat(it).isEqualTo("string"))
        .hasPathSatisfying(
            "$.components.schemas.RegisteredLearnerView.properties.learner['$ref']",
            it -> assertThat(it).isEqualTo("#/components/schemas/LearnerView"))
        .doesNotHavePath("$.components.schemas.AccessKey")
        .extractingPath(
            "$.paths['/api/v1/learners'].post.responses['201'].content['application/json'].schema['$ref']")
        .isEqualTo("#/components/schemas/RegisteredLearnerView");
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
