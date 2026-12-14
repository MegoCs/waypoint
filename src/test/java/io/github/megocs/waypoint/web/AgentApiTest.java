package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.agent.LlmException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

@ApiTest
class AgentApiTest {

  @Autowired private ApiClient api;
  @Autowired private FakeLlmClient llm;

  @BeforeEach
  void llmAnswers() {
    llm.recover();
  }

  @Test
  void statusTellsWhichModelAnswers() {
    assertThat(api.get("/agent"))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$")
        .asMap()
        .containsOnlyKeys("state", "model", "detail", "lastFailure", "faultInjection")
        .containsEntry("state", "ONLINE")
        .containsEntry("model", "fake-model")
        .containsEntry("faultInjection", null);
  }

  @Test
  void statusTurnsDegradedWhenTheLlmKeepsFailing() {
    String ada = api.registerAda();
    llm.failWith(LlmException.Kind.SERVER_ERROR);
    for (int attempt = 0; attempt < 3; attempt++) {
      assertThat(api.setFreeTextGoal(ada)).hasStatusOk();
    }

    assertThat(api.get("/agent"))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying("$.state", it -> assertThat(it).isEqualTo("DEGRADED"))
        .hasPathSatisfying(
            "$.lastFailure",
            it ->
                assertThat(it)
                    .asMap()
                    .containsOnlyKeys("operation", "reason", "at")
                    .containsEntry("operation", "interpret-goal"));
  }

  @Test
  void faultInjectionDoesNotExistUnlessEnabled() {
    assertThat(api.put("/agent/fault-injection", "{ \"fault\": \"OUTAGE\" }"))
        .hasStatus(404)
        .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
  }
}
