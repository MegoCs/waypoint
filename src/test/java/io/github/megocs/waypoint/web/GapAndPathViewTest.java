package io.github.megocs.waypoint.web;

import static io.github.megocs.waypoint.web.ApiClient.read;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The JSON of the two richest responses, field by field: the web UI depends on it. */
@ApiTest
class GapAndPathViewTest {

  @Autowired private ApiClient api;
  @Autowired private FakeLlmClient llm;

  private String ada;

  @BeforeEach
  void learnerWithAGoal() {
    llm.recover();
    ada = api.registerAda();
    api.setFreeTextGoal(ada);
  }

  @Test
  void gapItemExplainsWhereItsLevelsComeFrom() {
    api.put(ada + "/skills/" + Skills.SPRING_BOOT, "{ \"level\": \"BEGINNER\" }");

    assertThat(api.get(ada + "/gap"))
        .hasStatusOk()
        .bodyJson()
        .isStrictlyEqualTo(
            """
            {
              "goalTitle": "Backend Engineer (Java)",
              "summary": { "missing": 1, "partial": 1, "met": 0, "totalHours": 55 },
              "items": [
                {
                  "skillId": 13, "skillName": "Docker",
                  "currentLevel": "NONE", "inferredFrom": null,
                  "targetLevel": "BEGINNER", "status": "MISSING",
                  "origin": "AGENT", "rationale": "It ships as a container.", "estimatedHours": 10
                },
                {
                  "skillId": 56, "skillName": "Java",
                  "currentLevel": "BEGINNER",
                  "inferredFrom": { "skillId": 80, "skillName": "Spring Boot" },
                  "targetLevel": "INTERMEDIATE", "status": "PARTIAL",
                  "origin": "AGENT", "rationale": "The service is written in it.", "estimatedHours": 45
                }
              ]
            }
            """);
  }

  @Test
  void pathHasTheDocumentedFields() {
    assertThat(api.post(ada + "/path"))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying(
            "$",
            it ->
                assertThat(it)
                    .asMap()
                    .containsOnlyKeys("id", "revision", "notice", "progress", "steps", "changes"))
        .hasPathSatisfying(
            "$.progress",
            it ->
                assertThat(it)
                    .asMap()
                    .containsOnlyKeys(
                        "totalSteps",
                        "completedSteps",
                        "percentComplete",
                        "hoursCompleted",
                        "hoursRemaining",
                        "projectedCompletion",
                        "complete",
                        "nextStepId"))
        .hasPathSatisfying(
            "$.steps[0]",
            it ->
                assertThat(it)
                    .asMap()
                    .containsOnlyKeys(
                        "id",
                        "position",
                        "skillId",
                        "skillName",
                        "fromLevel",
                        "toLevel",
                        "status",
                        "baseHours",
                        "estimatedHours",
                        "completedAt",
                        "projectedFinish",
                        "addedInRevision",
                        "next",
                        "guidance"))
        .hasPathSatisfying(
            "$.steps[0].guidance",
            it ->
                assertThat(it)
                    .isEqualTo(
                        Map.of(
                            "source", "AGENT",
                            "focus", List.of("What differs from C#"),
                            "practice", "Port a small service.",
                            "doneWhen", "It passes its old tests.",
                            "transferNote", "You know C#, so skim the syntax.")));
  }

  @Test
  void pathHistoryLeavesTheSkillOutOfChangesToThePathAsAWhole() {
    assertThat(api.post(ada + "/path"))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.changes[-1]")
        .asMap()
        .containsOnlyKeys(
            "revision", "kind", "skillId", "skillName", "toLevel", "reason", "occurredAt")
        .containsEntry("kind", "PATH_CREATED")
        .containsEntry("skillId", null)
        .containsEntry("skillName", null)
        .containsEntry("toLevel", null);
  }

  @Test
  void pendingStepsHaveAProjectedDateAndFinishedStepsACompletionTime() {
    String firstStep = read(api.post(ada + "/path"), "$.progress.nextStepId");

    assertThat(api.complete(ada, firstStep))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying(
            "$.steps[*].position", it -> assertThat(it).asArray().containsExactly(0, 1, 2))
        .hasPathSatisfying(
            "$.steps[*].next", it -> assertThat(it).asArray().containsExactly(false, true, false))
        .hasPathSatisfying(
            "$.steps[0].completedAt",
            it -> assertThat(it).asString().matches("\\d{4}-\\d{2}-\\d{2}T[\\d:.]+Z"))
        .hasPathSatisfying("$.steps[0].projectedFinish", it -> assertThat(it).isNull())
        .hasPathSatisfying("$.steps[2].completedAt", it -> assertThat(it).isNull())
        .hasPathSatisfying(
            "$.steps[2].projectedFinish",
            it -> assertThat(it).asString().matches("\\d{4}-\\d{2}-\\d{2}"));
  }

  @Test
  void finishedPathHasNoNextStepAndNoProjection() {
    MvcTestResult path = api.post(ada + "/path");
    for (String next; (next = read(path, "$.progress.nextStepId")) != null; ) {
      path = api.complete(ada, next);
      assertThat(path).hasStatusOk();
    }

    assertThat(path)
        .bodyJson()
        .extractingPath("$.progress")
        .asMap()
        .containsEntry("complete", true)
        .containsEntry("percentComplete", 100)
        .containsEntry("hoursRemaining", 0)
        .containsEntry("projectedCompletion", null)
        .containsEntry("nextStepId", null);
  }
}
