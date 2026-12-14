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
  void registeringAnswersWithTheKeyTheProfileAndItsLocation() {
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
        .hasHeader("Location", "http://localhost/api/v1/learners/" + read(result, "$.learner.id"))
        .bodyJson()
        .isStrictlyEqualTo(
            """
            {
              "accessKey": "%s",
              "learner": {
                "id": "%s", "displayName": "Grace", "weeklyHours": 8, "createdAt": "%s",
                "skills": [
                  { "skillId": 91, "skillName": "C#", "level": "ADVANCED", "yearsOfExperience": 6.5 },
                  { "skillId": 56, "skillName": "Java", "level": "BEGINNER", "yearsOfExperience": 0.0 }
                ],
                "goal": null
              }
            }
            """
                .formatted(
                    read(result, "$.accessKey"),
                    read(result, "$.learner.id"),
                    read(result, "$.learner.createdAt")));
  }

  @Test
  void locationLeavesOutTheQueryOfTheRequest() {
    MvcTestResult result =
        api.post("/learners?source=demo", "{ \"displayName\": \"Grace\", \"weeklyHours\": 8 }");

    assertThat(result)
        .hasStatus(201)
        .hasHeader("Location", "http://localhost/api/v1/learners/" + read(result, "$.learner.id"));
  }

  @Test
  void skillsAreOptionalWhenRegistering() {
    assertThat(api.post("/learners", "{ \"displayName\": \"Linus\", \"weeklyHours\": 1 }"))
        .hasStatus(201)
        .bodyJson()
        .extractingPath("$.learner.skills")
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
  void learnersCannotBeListed() {
    api.registerAda();

    assertThat(api.get("/learners")).hasStatus(405).bodyText().doesNotContain("Ada");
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
}
