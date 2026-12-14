package io.github.megocs.waypoint.web;

import static io.github.megocs.waypoint.web.ApiClient.read;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@ApiTest
class LearnerApiTest {

  @Autowired private ApiClient api;

  @Test
  void registeringAnswersWithTheProfileAndItsLocation() {
    MvcTestResult result =
        api.post(
            "/learners",
            """
            {
              "displayName": "Grace", "weeklyHours": 8,
              "skills": [
                { "skillId": 56, "level": "BEGINNER" },
                { "skillId": 91, "level": "ADVANCED", "yearsOfExperience": 6.5 }
              ]
            }
            """);

    assertThat(result)
        .hasStatus(201)
        .hasHeader("Location", "http://localhost/api/v1/learners/" + read(result, "$.id"))
        .bodyJson()
        .isStrictlyEqualTo(
            """
            {
              "id": "%s", "displayName": "Grace", "weeklyHours": 8, "createdAt": "%s",
              "skills": [
                { "skillId": 91, "skillName": "C#", "level": "ADVANCED", "yearsOfExperience": 6.5 },
                { "skillId": 56, "skillName": "Java", "level": "BEGINNER", "yearsOfExperience": 0.0 }
              ],
              "goal": null
            }
            """
                .formatted(read(result, "$.id"), read(result, "$.createdAt")));
  }

  @Test
  void locationLeavesOutTheQueryOfTheRequest() {
    MvcTestResult result =
        api.post("/learners?source=demo", "{ \"displayName\": \"Grace\", \"weeklyHours\": 8 }");

    assertThat(result)
        .hasStatus(201)
        .hasHeader("Location", "http://localhost/api/v1/learners/" + read(result, "$.id"));
  }

  @Test
  void skillsAreOptionalWhenRegistering() {
    assertThat(api.post("/learners", "{ \"displayName\": \"Linus\", \"weeklyHours\": 1 }"))
        .hasStatus(201)
        .bodyJson()
        .extractingPath("$.skills")
        .asArray()
        .isEmpty();
  }

  @Test
  void nameAndHoursCanBeChanged() {
    assertThat(api.put(api.registerAda(), "{ \"displayName\": \"Ada L.\", \"weeklyHours\": 12 }"))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying("$.displayName", it -> assertThat(it).isEqualTo("Ada L."))
        .hasPathSatisfying("$.weeklyHours", it -> assertThat(it).isEqualTo(12));
  }

  @Test
  void skillsCanBeAddedAndRemoved() {
    String ada = api.registerAda();

    assertThat(api.put(ada + "/skills/" + Skills.JAVA, "{ \"level\": \"INTERMEDIATE\" }"))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.skills[*].skillName")
        .asArray()
        .containsExactly("C#", "Java");
    assertThat(api.delete(ada + "/skills/" + Skills.CSHARP))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.skills[*].skillName")
        .asArray()
        .containsExactly("Java");
  }

  @Test
  void listShowsEachLearnerWithTheirGoal() {
    String withoutGoal = api.registerAda();
    String withGoal = api.registerAda();
    api.put(withGoal + "/goal", "{ \"templateId\": \"backend-java\" }");

    MvcTestResult list = api.get("/learners");

    assertThat(list)
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying(
            "$[0]",
            it ->
                assertThat(it)
                    .asMap()
                    .containsOnlyKeys("id", "displayName", "goalTitle", "createdAt"))
        .hasPathSatisfying(
            goalTitleOf(withoutGoal), it -> assertThat(it).asArray().containsExactly((Object) null))
        .hasPathSatisfying(
            goalTitleOf(withGoal),
            it -> assertThat(it).asArray().containsExactly("Backend Engineer (Java)"));
  }

  @Test
  void deletedLearnerIsGoneTogetherWithTheirPath() {
    String ada = api.registerAda();
    api.put(ada + "/goal", "{ \"templateId\": \"backend-java\" }");
    api.post(ada + "/path");

    assertThat(api.delete(ada)).hasStatus(204).body().isEmpty();

    assertThat(api.get(ada)).hasStatus(404);
    assertThat(api.get(ada + "/path")).hasStatus(404);
    assertThat(api.delete(ada)).hasStatus(404);
  }

  private static String goalTitleOf(String learner) {
    return "$[?(@.id == '%s')].goalTitle"
        .formatted(learner.substring(learner.lastIndexOf('/') + 1));
  }
}
