package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Every way a request can be refused, and the problem detail that tells the caller why. */
@ApiTest
class ApiErrorsTest {

  private static final String BEGINNER_TARGET = "{ \"targetLevel\": \"BEGINNER\" }";
  private static final String BEGINNER_LEVEL = "{ \"level\": \"BEGINNER\" }";

  @Autowired private ApiClient api;
  @Autowired private MockMvcTester mvc;
  @Autowired private FakeLlmClient llm;

  @BeforeEach
  void llmAnswers() {
    llm.recover();
  }

  @Test
  void problemDetailsHaveTheDocumentedShape() {
    UUID nobody = UUID.randomUUID();

    assertThat(api.get("/learners/" + nobody))
        .hasStatus(404)
        .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
        .bodyJson()
        .isStrictlyEqualTo(
            """
            {
              "type": "about:blank", "title": "Not Found", "status": 404,
              "detail": "There is no learner with id %1$s",
              "instance": "/api/v1/learners/%1$s"
            }
            """
                .formatted(nobody));
  }

  @Test
  void validationNamesEveryRejectedField() {
    MvcTestResult result =
        api.post(
            "/learners",
            """
            {
              "displayName": " ", "weeklyHours": 81,
              "skills": [ { "level": "NONE", "yearsOfExperience": 61 } ]
            }
            """);

    assertThat(result)
        .hasStatus(400)
        .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
        .bodyJson()
        .hasPathSatisfying("$.type", it -> assertThat(it).isEqualTo("about:blank"))
        .hasPathSatisfying("$.title", it -> assertThat(it).isEqualTo("Bad Request"))
        .hasPathSatisfying("$.instance", it -> assertThat(it).isEqualTo("/api/v1/learners"))
        .extractingPath("$.errors")
        .asArray()
        .containsExactlyInAnyOrder(
            error("displayName", "must not be blank"),
            error("weeklyHours", "must be between 1 and 80"),
            error("skills[0].skillId", "must not be null"),
            error("skills[0].level", "must be one of BEGINNER, INTERMEDIATE, ADVANCED, EXPERT"),
            error("skills[0].yearsOfExperience", "must be between 0 and 60"));
  }

  @Test
  void valueOfTheWrongTypeIsReportedAsAFieldError() {
    MvcTestResult result =
        api.post(
            "/learners",
            """
            {
              "displayName": "Ada", "weeklyHours": 6,
              "skills": [ { "skillId": 56, "level": "WIZARD" } ]
            }
            """);

    assertThat(result)
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors")
        .asArray()
        .containsExactly(error("skills[0].level", "is not an accepted value"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "{ \"displayName\": ", "[]", "null"})
  void unreadableBodyIsABadRequestWithoutFieldErrors(String body) {
    assertThat(api.post("/learners", body))
        .hasStatus(400)
        .bodyJson()
        .doesNotHavePath("$.errors")
        .extractingPath("$.detail")
        .isEqualTo("The request body is missing or is not the JSON this endpoint expects.");
  }

  @Test
  void goalNeedsATemplateOrAKindAndATitle() {
    assertThat(api.put(api.registerAda() + "/goal", "{}"))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors")
        .asArray()
        .containsExactlyInAnyOrder(
            error("kind", "must not be null"), error("title", "must not be blank"));
  }

  @Test
  void goalCannotBeBothATemplateAndFreeText() {
    String body =
        """
        { "templateId": "backend-java", "kind": "ROLE", "title": "Java developer" }
        """;

    assertBadRequest(
        api.put(api.registerAda() + "/goal", body),
        "A goal needs either a templateId, or a kind and a title, but not both");
  }

  @Test
  void unknownTemplateIsABadRequest() {
    assertBadRequest(
        api.put(api.registerAda() + "/goal", "{ \"templateId\": \"astronaut\" }"),
        "There is no goal template 'astronaut'");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          /skills/56     | { "level": null }                              | level
          /skills/56     | { "level": "NONE" }                            | level
          /skills/56     | { "level": "EXPERT", "yearsOfExperience": -1 } | yearsOfExperience
          /gap/skills/56 | {}                                             | targetLevel
          /gap/skills/56 | { "targetLevel": "NONE" }                      | targetLevel
          /goal          | { "kind": "HOBBY", "title": "Java" }           | kind
          /goal          | { "templateId": " " }                          | templateId
          """)
  void subresourcesValidateTheirBodies(String path, String body, String rejectedField) {
    assertThat(api.put(api.registerAda() + path, body))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[*].field")
        .asArray()
        .containsExactly(rejectedField);
  }

  @ParameterizedTest
  @ValueSource(strings = {"\\u0000", "\\u0007", "\\n", "\\u0085"})
  void textThatCannotBeShownOnOneLineIsRejected(String escaped) {
    String ada = api.registerAda();
    String name = "{ \"displayName\": \"A%sda\", \"weeklyHours\": 6 }".formatted(escaped);
    String goal = "{ \"kind\": \"ROLE\", \"title\": \"Ja%sva\" }".formatted(escaped);

    assertRejectedField(api.post("/learners", name), "displayName");
    assertRejectedField(api.put(ada, name), "displayName");
    assertRejectedField(api.put(ada + "/goal", goal), "title");
  }

  @Test
  void descriptionMayHaveSeveralLinesButNoOtherControlCharacters() {
    String goal = api.registerAda() + "/goal";
    String body = "{ \"kind\": \"ROLE\", \"title\": \"Java\", \"description\": \"%s\" }";

    assertRejectedField(api.put(goal, body.formatted("one\\u0000two")), "description");
    assertThat(api.put(goal, body.formatted("one\\r\\n\\ttwo"))).hasStatusOk();
  }

  @Test
  void messagesAreEnglishWhateverTheBrowserPrefers() {
    assertThat(
            mvc.post()
                .uri("/api/v1/learners")
                .header(HttpHeaders.ACCEPT_LANGUAGE, "de-DE,de;q=0.9")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ \"displayName\": \"\", \"weeklyHours\": 0 }"))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors")
        .asArray()
        .containsExactlyInAnyOrder(
            error("displayName", "must not be blank"),
            error("weeklyHours", "must be between 1 and 80"));
  }

  @Test
  void malformedIdIsABadRequest() {
    assertThat(api.get("/learners/42")).hasStatus(400).bodyJson().hasPath("$.detail");
  }

  @Test
  void unknownLearnerIsNotFoundAnywhere() {
    String nobody = "/learners/" + UUID.randomUUID();

    assertThat(
            List.of(
                api.get(nobody),
                api.put(nobody, "{ \"displayName\": \"Bob\", \"weeklyHours\": 5 }"),
                api.delete(nobody),
                api.put(nobody + "/skills/56", BEGINNER_LEVEL),
                api.delete(nobody + "/skills/56"),
                api.setFreeTextGoal(nobody),
                api.put(nobody + "/goal", "{ \"templateId\": \"backend-java\" }"),
                api.get(nobody + "/gap"),
                api.put(nobody + "/gap/skills/56", BEGINNER_TARGET),
                api.delete(nobody + "/gap/skills/56"),
                api.get(nobody + "/path"),
                api.post(nobody + "/path"),
                api.post(nobody + "/path/tailoring"),
                api.complete(nobody, UUID.randomUUID().toString())))
        .allSatisfy(result -> assertThat(result).hasStatus(404));
  }

  @Test
  void unknownSkillIsNotFound() {
    String ada = api.registerAda();
    api.setFreeTextGoal(ada);

    assertThat(
            List.of(
                api.put(ada + "/skills/" + Skills.UNKNOWN, BEGINNER_LEVEL),
                api.delete(ada + "/skills/" + Skills.UNKNOWN),
                api.put(ada + "/gap/skills/" + Skills.UNKNOWN, BEGINNER_TARGET),
                api.delete(ada + "/gap/skills/" + Skills.UNKNOWN)))
        .allSatisfy(result ->
            assertThat(result)
                .hasStatus(404)
                .bodyJson()
                .extractingPath("$.detail")
                .isEqualTo("There is no skill with id 999999 in the skill graph"));
  }

  @Test
  void learnerCannotBeRegisteredWithAnUnknownSkill() {
    String body =
        """
        {
          "displayName": "Ada", "weeklyHours": 6,
          "skills": [ { "skillId": 999999, "level": "BEGINNER" } ]
        }
        """;

    assertThat(api.post("/learners", body)).hasStatus(404);
  }

  @Test
  void pathAndStepsThatDoNotExistAreNotFound() {
    String ada = api.registerAda();
    api.setFreeTextGoal(ada);

    assertThat(api.get(ada + "/path")).hasStatus(404);
    assertThat(api.post(ada + "/path/tailoring")).hasStatus(404);

    api.post(ada + "/path");
    assertThat(api.complete(ada, UUID.randomUUID().toString())).hasStatus(404);
  }

  @Test
  void gapAndPathConflictWithAMissingGoal() {
    String ada = api.registerAda();

    assertThat(
            List.of(
                api.get(ada + "/gap"),
                api.put(ada + "/gap/skills/56", BEGINNER_TARGET),
                api.delete(ada + "/gap/skills/56"),
                api.post(ada + "/path")))
        .allSatisfy(result ->
            assertThat(result)
                .hasStatus(409)
                .bodyJson()
                .extractingPath("$.detail")
                .asString()
                .startsWith("Set a goal first"));
  }

  private static void assertRejectedField(MvcTestResult result, String field) {
    assertThat(result)
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[*].field")
        .asArray()
        .containsExactly(field);
  }

  private static void assertBadRequest(MvcTestResult result, String detail) {
    assertThat(result).hasStatus(400).bodyJson().extractingPath("$.detail").isEqualTo(detail);
  }

  private static Map<String, String> error(String field, String message) {
    return Map.of("field", field, "message", message);
  }
}
