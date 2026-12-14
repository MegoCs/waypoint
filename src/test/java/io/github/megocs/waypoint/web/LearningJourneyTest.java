package io.github.megocs.waypoint.web;

import static io.github.megocs.waypoint.web.ApiClient.body;
import static io.github.megocs.waypoint.web.ApiClient.read;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.agent.LlmException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** A learner's way through all capabilities, with the LLM answering and with the LLM failing. */
@ApiTest
class LearningJourneyTest {

  @Autowired private ApiClient api;
  @Autowired private FakeLlmClient llm;

  @BeforeEach
  void llmAnswers() {
    llm.recover();
  }

  @Test
  void leadsFromProfileAndGoalThroughGapAndPathToProgress() {
    String ada = api.registerAda();

    // A goal in her own words, interpreted by the LLM.
    assertThat(api.setFreeTextGoal(ada))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying("$.goal.analysis.source", it -> assertThat(it).isEqualTo("AGENT"))
        .hasPathSatisfying(
            "$.goal.analysis.summary", it -> assertThat(it).isEqualTo(FakeLlmClient.GOAL_SUMMARY))
        .hasPathSatisfying("$.goal.analysis.notice", it -> assertThat(it).isNull());

    // The gap between that goal and her C#, which she then adjusts.
    assertSkills(api.get(ada + "/gap"), "$.items", "Docker", "Java");
    assertSkills(
        api.put(ada + "/gap/skills/" + Skills.SPRING_BOOT, "{ \"targetLevel\": \"BEGINNER\" }"),
        "$.items",
        "Docker",
        "Java",
        "Spring Boot");
    assertSkills(
        api.delete(ada + "/gap/skills/" + Skills.DOCKER), "$.items", "Java", "Spring Boot");

    // The path, tailored by the LLM in the same request.
    MvcTestResult path = api.post(ada + "/path");
    assertSkills(path, "$.steps", "Java", "Spring Boot", "Java");
    assertGuidanceFrom("AGENT", path);
    assertThat(path)
        .bodyJson()
        .hasPathSatisfying("$.notice", it -> assertThat(it).isNull())
        .hasPathSatisfying("$.revision", it -> assertThat(it).isEqualTo(1))
        .hasPathSatisfying(
            "$.changes[*].kind",
            it ->
                assertThat(it)
                    .asArray()
                    .containsExactly(
                        "EFFORT_ADJUSTED", "EFFORT_ADJUSTED", "EFFORT_ADJUSTED", "PATH_CREATED"));

    // Finishing the first step moves progress on and raises her profile.
    String firstStep = read(path, "$.progress.nextStepId");
    assertThat(api.complete(ada, firstStep))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying("$.progress.completedSteps", it -> assertThat(it).isEqualTo(1))
        .hasPathSatisfying("$.steps[0].id", it -> assertThat(it).isEqualTo(firstStep))
        .hasPathSatisfying("$.steps[0].status", it -> assertThat(it).isEqualTo("DONE"))
        .hasPathSatisfying("$.changes[0].kind", it -> assertThat(it).isEqualTo("STEP_COMPLETED"));
    assertThat(api.get(ada))
        .bodyJson()
        .extractingPath("$.skills[?(@.skillName == 'Java')].level")
        .asArray()
        .containsExactly("BEGINNER");

    // Bringing Docker back replans the path, and the history says why.
    api.put(ada + "/gap/skills/" + Skills.DOCKER, "{ \"targetLevel\": \"BEGINNER\" }");
    MvcTestResult replanned = api.get(ada + "/path");
    assertSkills(replanned, "$.steps", "Java", "Docker", "Spring Boot", "Java");
    assertThat(replanned)
        .bodyJson()
        .hasPathSatisfying("$.revision", it -> assertThat(it).isEqualTo(2))
        .hasPathSatisfying("$.changes[0].kind", it -> assertThat(it).isEqualTo("STEP_ADDED"))
        .hasPathSatisfying("$.changes[0].skillName", it -> assertThat(it).isEqualTo("Docker"))
        .hasPathSatisfying(
            "$.changes[0].reason",
            it -> assertThat(it).isEqualTo("Requirement set: Docker at Beginner"));

    // The new step has standard guidance until she asks the coach about it.
    assertGuidanceFrom("AGENT", api.post(ada + "/path/tailoring"));
  }

  @Test
  void answersWithRulesAndSaysSoWhenTheLlmFails() {
    String ada = api.registerAda();
    llm.failWith(LlmException.Kind.OVERLOADED);

    assertThat(api.setFreeTextGoal(ada))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying("$.goal.analysis.source", it -> assertThat(it).isEqualTo("RULES"))
        .hasPathSatisfying(
            "$.goal.analysis.notice",
            it -> assertThat(it).asString().contains("the AI service is overloaded"));

    MvcTestResult path = api.post(ada + "/path");
    assertGuidanceFrom("RULES", path);
    assertThat(path)
        .bodyJson()
        .extractingPath("$.notice")
        .asString()
        .contains("the AI service is overloaded");
  }

  @Test
  void tailorsThePathOnceTheLlmIsBack() {
    String ada = api.registerAda();
    api.setFreeTextGoal(ada);
    llm.failWith(LlmException.Kind.TIMEOUT);
    assertGuidanceFrom("RULES", api.post(ada + "/path"));

    llm.recover();
    MvcTestResult retried = api.post(ada + "/path/tailoring");

    assertGuidanceFrom("AGENT", retried);
    assertThat(retried).bodyJson().extractingPath("$.notice").isNull();
  }

  @Test
  void templateGoalNeedsNoLlm() {
    String ada = api.registerAda();
    llm.failWith(LlmException.Kind.OVERLOADED);

    assertThat(api.put(ada + "/goal", "{ \"templateId\": \"backend-java\" }"))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying(
            "$.goal.title", it -> assertThat(it).isEqualTo("Backend Engineer (Java)"))
        .hasPathSatisfying("$.goal.analysis.source", it -> assertThat(it).isEqualTo("TEMPLATE"))
        .hasPathSatisfying("$.goal.analysis.notice", it -> assertThat(it).isNull());
  }

  @Test
  void completingAStepTwiceChangesNothing() {
    String ada = api.registerAda();
    api.setFreeTextGoal(ada);
    String step = read(api.post(ada + "/path"), "$.progress.nextStepId");
    MvcTestResult first = api.complete(ada, step);

    MvcTestResult second = api.complete(ada, step);

    assertThat(second).hasStatusOk().bodyJson().isStrictlyEqualTo(body(first));
  }

  private static void assertSkills(MvcTestResult result, String listPath, String... names) {
    assertThat(result)
        .hasStatusOk()
        .bodyJson()
        .extractingPath(listPath + "[*].skillName")
        .asArray()
        .containsExactly((Object[]) names);
  }

  private static void assertGuidanceFrom(String source, MvcTestResult path) {
    assertThat(path)
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.steps[*].guidance.source")
        .asArray()
        .isNotEmpty()
        .containsOnly(source);
  }
}
