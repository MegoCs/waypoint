package io.github.megocs.waypoint.web;

import io.github.megocs.waypoint.agent.LlmClient;
import io.github.megocs.waypoint.agent.LlmException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.json.JsonMapper;

/**
 * An LLM that answers from a script. It returns JSON that is parsed into the requested type, as the
 * real client does, so these tests depend on the shape of an answer and not on the agent's classes.
 */
@Primary
class FakeLlmClient implements LlmClient {

  static final String GOAL_SUMMARY = "You need solid Java and a first command of Docker.";

  private static final Pattern STEP_KEY = Pattern.compile("^- key (\\S+):", Pattern.MULTILINE);

  private final JsonMapper json;
  private final CircuitBreaker circuitBreaker;
  private volatile LlmException.@Nullable Kind failure;

  FakeLlmClient(JsonMapper json, CircuitBreaker circuitBreaker) {
    this.json = json;
    this.circuitBreaker = circuitBreaker;
  }

  void failWith(LlmException.Kind kind) {
    failure = kind;
  }

  /** Answers again, and lets the circuit breaker forget the failures so far. */
  void recover() {
    failure = null;
    circuitBreaker.reset();
  }

  @Override
  public <T> T complete(Prompt prompt, Class<T> responseType) {
    LlmException.Kind kind = failure;
    if (kind != null) {
      throw new LlmException(kind, "Scripted failure");
    }
    String answer = prompt.user().contains("<steps>") ? coaching(prompt) : goalInterpretation();
    return json.readValue(answer, responseType);
  }

  private static String goalInterpretation() {
    return """
    {
      "summary": "%s",
      "skills": [
        { "skillId": %d, "level": "INTERMEDIATE", "rationale": "The service is written in it." },
        { "skillId": %d, "level": "BEGINNER", "rationale": "It ships as a container." }
      ]
    }
    """
        .formatted(GOAL_SUMMARY, Skills.JAVA, Skills.DOCKER);
  }

  /** Advice for every step in the prompt, with a time saving that relies on knowing C#. */
  private static String coaching(Prompt prompt) {
    return STEP_KEY
        .matcher(prompt.user())
        .results()
        .map(step ->
            """
            {
              "step": "%s",
              "focus": ["What differs from C#"],
              "practice": "Port a small service.",
              "doneWhen": "It passes its old tests.",
              "transferNote": "You know C#, so skim the syntax.",
              "transferFromSkillIds": [%d],
              "effortReductionPercent": 30
            }
            """
                .formatted(step.group(1), Skills.CSHARP))
        .collect(Collectors.joining(",", "{ \"steps\": [", "] }"));
  }

  @Override
  public boolean isConfigured() {
    return true;
  }

  @Override
  public String model() {
    return "fake-model";
  }
}
