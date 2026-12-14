package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Sends requests the way a client of the API would, and knows the few that most tests start with.
 */
class ApiClient {

  private static final String BASE = "/api/v1";

  private final MockMvcTester mvc;

  ApiClient(MockMvcTester mvc) {
    this.mvc = mvc;
  }

  MvcTestResult get(String path) {
    return mvc.get().uri(BASE + path).exchange();
  }

  MvcTestResult delete(String path) {
    return mvc.delete().uri(BASE + path).exchange();
  }

  MvcTestResult post(String path) {
    return mvc.post().uri(BASE + path).exchange();
  }

  MvcTestResult post(String path, String body) {
    return mvc.post()
        .uri(BASE + path)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  MvcTestResult put(String path, String body) {
    return mvc.put()
        .uri(BASE + path)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  /**
   * Registers Ada, an advanced C# developer with six hours a week.
   *
   * @return the path of the new learner, such as {@code /learners/4f1c…}
   */
  String registerAda() {
    MvcTestResult result =
        post(
            "/learners",
            """
            {
              "displayName": "Ada", "weeklyHours": 6,
              "skills": [ { "skillId": %d, "level": "ADVANCED", "yearsOfExperience": 6 } ]
            }
            """
                .formatted(Skills.CSHARP));
    assertThat(result).hasStatus(201);
    return "/learners/" + read(result, "$.id");
  }

  /** Sets a goal that both the fake LLM and the rules read as Java plus Docker. */
  MvcTestResult setFreeTextGoal(String learner) {
    return put(
        learner + "/goal",
        """
        {
          "kind": "ROLE", "title": "Backend Engineer (Java)",
          "description": "Build services in Java and run them with Docker."
        }
        """);
  }

  MvcTestResult complete(String learner, String stepId) {
    return post(learner + "/path/steps/" + stepId + "/completion");
  }

  /** The text at a JSON path of a response, or {@code null} when the value there is null. */
  static String read(MvcTestResult result, String jsonPath) {
    return JsonPath.read(body(result), jsonPath);
  }

  static String body(MvcTestResult result) {
    try {
      return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    } catch (UnsupportedEncodingException e) {
      throw new AssertionError("UTF-8 is always supported", e);
    }
  }
}
