package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Sends requests the way a client of the API would, and knows the few that most tests start with.
 * Remembers the access key of every learner it registers and sends it with each request about them.
 */
class ApiClient {

  private static final String BASE = "/api/v1";

  /** The path of a learner, at the start of the path of everything that belongs to them. */
  private static final Pattern LEARNER = Pattern.compile("/learners/[^/?]+");

  /** A well-formed key that opens nobody, for learners this client did not register. */
  static final String KEY_OF_NOBODY = "wp_" + "0".repeat(43);

  private final MockMvcTester mvc;
  private final Map<String, String> keys = new ConcurrentHashMap<>();

  ApiClient(MockMvcTester mvc) {
    this.mvc = mvc;
  }

  MvcTestResult get(String path) {
    return withKey(mvc.get().uri(BASE + path), path).exchange();
  }

  MvcTestResult delete(String path) {
    return withKey(mvc.delete().uri(BASE + path), path).exchange();
  }

  MvcTestResult post(String path) {
    return withKey(mvc.post().uri(BASE + path), path).exchange();
  }

  MvcTestResult post(String path, String body) {
    MvcTestResult result =
        withKey(mvc.post().uri(BASE + path), path)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body)
            .exchange();
    if (result.getResponse().getStatus() == HttpStatus.CREATED.value()) {
      keys.put("/learners/" + read(result, "$.learner.id"), read(result, "$.accessKey"));
    }
    return result;
  }

  MvcTestResult put(String path, String body) {
    return withKey(mvc.put().uri(BASE + path), path)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  private MockMvcRequestBuilder withKey(MockMvcRequestBuilder request, String path) {
    Matcher learner = LEARNER.matcher(path);
    return learner.lookingAt()
        ? request.header(HttpHeaders.AUTHORIZATION, "Bearer " + keyOf(learner.group()))
        : request;
  }

  /** The access key of a learner, given their path as {@link #registerAda} returns it. */
  String keyOf(String learner) {
    return keys.getOrDefault(learner, KEY_OF_NOBODY);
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
    return "/learners/" + read(result, "$.learner.id");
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
