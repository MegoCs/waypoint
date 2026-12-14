package io.github.megocs.waypoint.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.http.Interceptor;
import io.github.megocs.waypoint.agent.AgentGoalInterpreter.GoalDraft;
import io.github.megocs.waypoint.agent.AgentGoalInterpreter.SkillTarget;
import io.github.megocs.waypoint.agent.AgentGoalInterpreter.TargetLevel;
import io.github.megocs.waypoint.agent.AgentStepCoach.CoachingDraft;
import io.github.megocs.waypoint.agent.AgentStepCoach.StepAdvice;
import io.github.megocs.waypoint.agent.LlmException.Kind;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** Runs the real SDK against a local stand-in for the Messages API. */
class AnthropicLlmClientTest {

  private static final LlmClient.Prompt PROMPT =
      new LlmClient.Prompt("You plan learning paths.", "I want to learn Java.");

  private static final String GOAL_JSON =
      """
      {
        "summary": "You need solid Java.",
        "skills": [ { "skillId": 56, "level": "ADVANCED", "rationale": "The core language" } ]
      }
      """;

  private StubAnthropicServer server;

  @BeforeEach
  void startServer() throws IOException {
    server = new StubAnthropicServer();
  }

  @AfterEach
  void stopServer() {
    server.close();
  }

  @Test
  void parsesTheAnswerIntoTheRequestedRecord() {
    server.respondWithText("end_turn", GOAL_JSON);

    GoalDraft draft = client().complete(PROMPT, GoalDraft.class);

    assertThat(draft)
        .isEqualTo(
            new GoalDraft(
                "You need solid Java.",
                List.of(new SkillTarget(56, TargetLevel.ADVANCED, "The core language"))));
  }

  @Test
  void readsCoachingAdviceToo() {
    server.respondWithText(
        "end_turn",
        """
        { "steps": [ {
          "step": "56:BEGINNER", "focus": ["Records", "Streams"], "practice": "Port a CLI tool",
          "doneWhen": "It runs", "transferNote": "You know C#", "transferFromSkillIds": [91],
          "effortReductionPercent": 30 } ] }
        """);

    assertThat(client().complete(PROMPT, CoachingDraft.class).steps())
        .containsExactly(
            new StepAdvice(
                "56:BEGINNER",
                List.of("Records", "Streams"),
                "Port a CLI tool",
                "It runs",
                "You know C#",
                List.of(91),
                30));
  }

  @Test
  void findsTheAnswerBehindThinkingAndFallbackBlocks() {
    server.respond(
        200,
        StubAnthropicServer.message(
            "end_turn",
            """
            [
              { "type": "thinking", "thinking": "", "signature": "c2ln" },
              { "type": "fallback", "from": { "model": "claude-opus-5-5" },
                "to": { "model": "claude-opus-4-8" } },
              { "type": "text", "text": %s }
            ]
            """
                .formatted(StubAnthropicServer.quoted(GOAL_JSON))));

    assertThat(client().complete(PROMPT, GoalDraft.class).skills()).hasSize(1);
  }

  @Test
  void sendsModelLimitsPromptSchemaAndEffort() {
    server.respondWithText("end_turn", GOAL_JSON);

    client().complete(PROMPT, GoalDraft.class);

    StubAnthropicServer.Received request = server.received();
    JsonNode body = request.body();
    assertThat(request.path()).isEqualTo("/v1/messages");
    assertThat(body.path("model").asString()).isEqualTo("claude-test-model");
    assertThat(body.path("max_tokens").asInt()).isEqualTo(1234);
    assertThat(body.path("system").asString()).isEqualTo(PROMPT.system());
    assertThat(body.at("/messages/0/role").asString()).isEqualTo("user");
    assertThat(body.at("/messages/0/content").asString()).isEqualTo(PROMPT.user());
    assertThat(body.at("/output_config/effort").asString()).isEqualTo("medium");
    assertThat(body.at("/output_config/format/type").asString()).isEqualTo("json_schema");
    JsonNode schema = body.at("/output_config/format/schema");
    assertThat(schema.path("properties").propertyNames())
        .containsExactlyInAnyOrder("summary", "skills");
    assertThat(schema.toString())
        .contains("Never invent an id")
        .contains("BEGINNER", "INTERMEDIATE", "ADVANCED", "EXPERT");
  }

  @Test
  void asksForAFallbackModelOnRefusalWhenEnabled() {
    server.respondWithText("end_turn", GOAL_JSON);

    client(true, Duration.ofSeconds(10)).complete(PROMPT, GoalDraft.class);

    assertThat(server.received().body().path("fallbacks").asString()).isEqualTo("default");
    assertThat(server.received().betaHeader()).contains("server-side-fallback-2026-07-01");
  }

  @Test
  void sendsNoFallbackRequestWhenDisabled() {
    server.respondWithText("end_turn", GOAL_JSON);

    client().complete(PROMPT, GoalDraft.class);

    assertThat(server.received().body().has("fallbacks")).isFalse();
    assertThat(String.valueOf(server.received().betaHeader())).doesNotContain("fallback");
  }

  @ParameterizedTest
  @CsvSource({
    "400, invalid_request_error, REQUEST_REJECTED",
    "401, authentication_error,  UNAUTHORIZED",
    "403, permission_error,      UNAUTHORIZED",
    "404, not_found_error,       REQUEST_REJECTED",
    "413, request_too_large,     REQUEST_REJECTED",
    "422, invalid_request_error, REQUEST_REJECTED",
    "429, rate_limit_error,      RATE_LIMITED",
    "500, api_error,             SERVER_ERROR",
    "503, api_error,             SERVER_ERROR",
    "529, overloaded_error,      OVERLOADED"
  })
  void classifiesHttpErrors(int status, String type, Kind expected) {
    server.respond(
        status,
        """
        { "type": "error", "error": { "type": "%s", "message": "Because of a test" } }
        """
            .formatted(type));

    assertThat(failure().kind()).isEqualTo(expected);
  }

  @Test
  void keepsTheReasonTheApiGaveForTheLog() {
    server.respond(
        400,
        """
        { "type": "error",
          "error": { "type": "invalid_request_error", "message": "max_tokens is too large" } }
        """);

    assertThat(failure())
        .hasMessageContaining("400")
        .hasMessageContaining("max_tokens is too large");
  }

  @Test
  void classifiesAnErrorPageFromAProxy() {
    server.respond(502, "<html>Bad gateway</html>");

    assertThat(failure().kind()).isEqualTo(Kind.SERVER_ERROR);
  }

  @Test
  void aRefusalIsRefusedEvenWithoutContent() {
    server.respond(200, StubAnthropicServer.message("refusal", "[]"));

    assertThat(failure().kind()).isEqualTo(Kind.REFUSED);
  }

  @Test
  void anAnswerCutOffAtTheTokenLimitIsInvalid() {
    server.respondWithText("max_tokens", "{ \"summary\": \"You need sol");

    assertThat(failure().kind()).isEqualTo(Kind.INVALID_RESPONSE);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Sure! You should learn Java.",
        "",
        "null",
        "[]",
        "{ \"summary\": \"ok\", \"skills\": \"Java\" }",
        "{ \"summary\": \"ok\", \"skills\": [ { \"skillId\": 56, \"level\": \"GURU\" } ] }"
      })
  void textThatDoesNotFitTheSchemaIsInvalid(String text) {
    server.respondWithText("end_turn", text);

    assertThat(failure().kind()).isEqualTo(Kind.INVALID_RESPONSE);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "[]", "not json", "{ \"content\": 5, \"stop_reason\": 7 }"})
  void aBodyThatIsNotAMessageIsInvalid(String body) {
    server.respond(200, body);

    assertThat(failure().kind()).isEqualTo(Kind.INVALID_RESPONSE);
  }

  @Test
  void anAnswerWithoutTextIsInvalid() {
    server.respond(200, StubAnthropicServer.message("end_turn", "[]"));

    assertThat(failure().kind()).isEqualTo(Kind.INVALID_RESPONSE);
  }

  @Test
  void aResponseSlowerThanTheRequestTimeoutIsATimeout() {
    server.stopResponding();

    assertThat(failure(client(false, Duration.ofMillis(200))).kind()).isEqualTo(Kind.TIMEOUT);
  }

  @Test
  void aClosedPortIsAConnectionFailure() {
    AnthropicLlmClient client = client();
    server.close();

    assertThat(failure(client).kind()).isEqualTo(Kind.CONNECTION);
  }

  @Test
  void withoutCredentialsNothingIsSentAndTheClientReportsItself() {
    AnthropicLlmClient client = client(sdk(Duration.ofSeconds(10)).apiKey(Optional.empty()), false);

    assertThat(client.isConfigured()).as("not known before the first call").isTrue();
    assertThat(failure(client).kind()).isEqualTo(Kind.NOT_CONFIGURED);
    assertThat(client.isConfigured()).isFalse();
    assertThat(server.hasReceivedRequests()).isFalse();
  }

  @Test
  void aBearerTokenCountsAsCredentials() {
    server.respondWithText("end_turn", GOAL_JSON);
    AnthropicLlmClient client =
        client(sdk(Duration.ofSeconds(10)).apiKey(Optional.empty()).authToken("test-token"), false);

    assertThat(client.complete(PROMPT, GoalDraft.class)).isNotNull();
  }

  @Test
  void staysConfiguredAfterFailuresThatAreNotAboutMissingCredentials() {
    AnthropicLlmClient client = client();
    server.respond(401, "{}");
    failure(client);

    assertThat(client.isConfigured()).isTrue();
    assertThat(client.model()).isEqualTo("claude-test-model");
  }

  private LlmException failure() {
    return failure(client());
  }

  private static LlmException failure(AnthropicLlmClient client) {
    LlmException failure =
        catchThrowableOfType(LlmException.class, () -> client.complete(PROMPT, GoalDraft.class));
    assertThat(failure).isNotNull();
    return failure;
  }

  private AnthropicLlmClient client() {
    return client(false, Duration.ofSeconds(10));
  }

  private AnthropicLlmClient client(boolean refusalFallbacks, Duration requestTimeout) {
    return client(sdk(requestTimeout), refusalFallbacks);
  }

  /** The SDK set up as in {@link AgentConfiguration}, except that nothing comes from the host. */
  private AnthropicOkHttpClient.Builder sdk(Duration requestTimeout) {
    return AnthropicOkHttpClient.builder()
        .apiKey("test-key")
        .baseUrl(server.baseUrl())
        .maxRetries(0)
        .timeout(requestTimeout)
        .addInterceptor(Interceptor.syncOnly(AgentConfiguration::requireCredentials));
  }

  private static AnthropicLlmClient client(
      AnthropicOkHttpClient.Builder sdk, boolean refusalFallbacks) {
    Duration unused = Duration.ofSeconds(1);
    var properties =
        new AgentProperties(
            AgentProperties.Mode.AUTO,
            "claude-test-model",
            AgentProperties.Effort.MEDIUM,
            1234,
            unused,
            unused,
            0,
            refusalFallbacks,
            new AgentProperties.CircuitBreaker(3, unused),
            new AgentProperties.FaultInjection(false));
    return new AnthropicLlmClient(sdk.build(), properties);
  }
}
