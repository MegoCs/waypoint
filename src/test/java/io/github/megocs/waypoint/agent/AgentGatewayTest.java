package io.github.megocs.waypoint.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Duration;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AgentGatewayTest {

  private static final String OPERATION = "greet";
  private static final LlmClient.Prompt PROMPT = new LlmClient.Prompt("Be kind.", "Hello?");

  private record Greeting(String text) {}

  private final ScriptedLlmClient llm = new ScriptedLlmClient();
  private AgentFixture agent = AgentFixture.around(llm);

  @AfterEach
  void stopExecutor() {
    agent.close();
  }

  @Test
  void returnsTheAnswer() {
    llm.answer(new Greeting("Hello!"));

    assertThat(ask()).isEqualTo(new AgentResult.Answered<>(new Greeting("Hello!")));
    assertThat(llm.lastPrompt()).isEqualTo(PROMPT);
    assertThat(agent.calls(OPERATION, "answered")).isOne();
  }

  @ParameterizedTest
  @EnumSource
  void everyKindOfFailureIsAnOutcomeNotAnException(LlmException.Kind kind) {
    llm.alwaysFail(kind);

    AgentResult<Greeting> result = ask();

    boolean retryingHelps =
        switch (kind) {
          case RATE_LIMITED, OVERLOADED, SERVER_ERROR, CONNECTION, TIMEOUT, INVALID_RESPONSE ->
              true;
          // Nobody but the operator can fix credentials.
          case NOT_CONFIGURED, UNAUTHORIZED -> false;
          case REQUEST_REJECTED, REFUSED -> false;
        };
    assertThat(result).isEqualTo(new AgentResult.Unavailable<>(kind.description(), retryingHelps));
    assertThat(agent.calls(OPERATION, kind.name().toLowerCase(Locale.ROOT))).isOne();
  }

  @Test
  void containsAnUnexpectedExceptionFromTheClient() {
    llm.fail(Greeting.class, new IllegalStateException("bug in the client"));

    assertThat(ask()).isInstanceOf(AgentResult.Unavailable.class);
    assertThat(agent.calls(OPERATION, "server_error")).isOne();
  }

  @Test
  void isUnavailableWhileTheServiceIsShuttingDown() {
    agent.executor.shutdown();

    assertThat(ask()).isInstanceOf(AgentResult.Unavailable.class);
  }

  @Test
  void givesUpAtTheDeadlineAndCancelsTheCall() throws InterruptedException {
    restartWith(Duration.ofMillis(50), Duration.ofMinutes(1));
    llm.hang(Greeting.class);

    AgentResult<Greeting> result = ask(); // the scripted call would hang for a minute

    assertThat(result)
        .isEqualTo(new AgentResult.Unavailable<>("the AI service took too long to answer", true));
    assertThat(llm.awaitInterruption()).as("the abandoned call was interrupted").isTrue();
    assertThat(agent.calls(OPERATION, "timeout")).isOne();
  }

  @Test
  void anInterruptedCallerGetsAnOutcomeAndStaysInterrupted() throws InterruptedException {
    llm.hang(Greeting.class);

    Thread.currentThread().interrupt();
    AgentResult<Greeting> result = ask();

    assertThat(Thread.interrupted()).isTrue();
    assertThat(result).isInstanceOf(AgentResult.Unavailable.class);
  }

  @Test
  void interruptedCallersDoNotCountAsAnOutage() {
    for (int i = 0; i < AgentFixture.FAILURE_THRESHOLD; i++) {
      llm.hang(Greeting.class);
      Thread.currentThread().interrupt();
      ask();
      assertThat(Thread.interrupted()).isTrue();
    }

    assertThat(agent.calls(OPERATION, "interrupted")).isEqualTo(AgentFixture.FAILURE_THRESHOLD);
    assertThat(agent.gateway.status().state()).isEqualTo(AgentStatus.State.ONLINE);
  }

  @Test
  void metricNamesDoNotDependOnTheLocaleOfTheHost() {
    llm.alwaysFail(LlmException.Kind.INVALID_RESPONSE);
    Locale hostLocale = Locale.getDefault();
    Locale.setDefault(Locale.of("tr")); // lower-cases I to a dotless i
    try {
      ask();
    } finally {
      Locale.setDefault(hostLocale);
    }

    assertThat(agent.calls(OPERATION, "invalid_response")).isOne();
  }

  @ParameterizedTest
  @EnumSource(names = {"UNAUTHORIZED", "RATE_LIMITED", "OVERLOADED", "SERVER_ERROR", "CONNECTION"})
  void stopsCallingAfterConsecutiveOutages(LlmException.Kind outage) {
    llm.alwaysFail(outage);
    askTimes(AgentFixture.FAILURE_THRESHOLD);

    AgentResult<Greeting> shortCircuited = ask();

    assertThat(shortCircuited)
        .isEqualTo(
            new AgentResult.Unavailable<>(
                "the AI service has been failing, so it is being given a short rest", true));
    assertThat(llm.calls()).hasSize(AgentFixture.FAILURE_THRESHOLD);
    assertThat(agent.calls(OPERATION, "circuit_open")).isOne();
  }

  @Test
  void timeoutsCountAsOutages() {
    restartWith(Duration.ofMillis(20), Duration.ofMinutes(1));
    for (int i = 0; i < AgentFixture.FAILURE_THRESHOLD; i++) {
      llm.hang(Greeting.class);
    }
    askTimes(AgentFixture.FAILURE_THRESHOLD);

    assertThat(agent.circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
  }

  @Test
  void oneAnswerBetweenFailuresKeepsTheLlmInUse() {
    for (int i = 0; i < AgentFixture.FAILURE_THRESHOLD - 1; i++) {
      llm.fail(Greeting.class, new LlmException(LlmException.Kind.OVERLOADED, "busy"));
    }
    llm.answer(new Greeting("Back again"));
    llm.fail(Greeting.class, new LlmException(LlmException.Kind.OVERLOADED, "busy"));
    askTimes(AgentFixture.FAILURE_THRESHOLD + 1);

    llm.answer(new Greeting("Still here"));

    assertThat(ask()).isInstanceOf(AgentResult.Answered.class);
  }

  @ParameterizedTest
  @EnumSource(names = {"REFUSED", "INVALID_RESPONSE", "REQUEST_REJECTED"})
  void failuresOfASingleRequestNeverOpenTheCircuit(LlmException.Kind kind) {
    llm.alwaysFail(kind);
    askTimes(3 * AgentFixture.FAILURE_THRESHOLD);

    assertThat(llm.calls()).hasSize(3 * AgentFixture.FAILURE_THRESHOLD);
    assertThat(agent.gateway.status().state()).isEqualTo(AgentStatus.State.ONLINE);
  }

  @Test
  void recoversWithTheFirstAnswerAfterTheRest() {
    restartWith(Duration.ofSeconds(10), Duration.ofMillis(50));
    llm.alwaysFail(LlmException.Kind.OVERLOADED);
    askTimes(AgentFixture.FAILURE_THRESHOLD);
    assertThat(agent.gateway.status().state()).isEqualTo(AgentStatus.State.DEGRADED);

    llm.answer(new Greeting("I am back"));
    await().atMost(Duration.ofSeconds(5)).until(() -> ask() instanceof AgentResult.Answered);

    assertThat(agent.circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    assertThat(agent.gateway.status().state()).isEqualTo(AgentStatus.State.ONLINE);
  }

  @Test
  void restsAgainWhenTheTrialCallAfterTheRestFails() {
    restartWith(Duration.ofSeconds(10), Duration.ofMillis(50));
    llm.alwaysFail(LlmException.Kind.OVERLOADED);
    askTimes(AgentFixture.FAILURE_THRESHOLD);

    await()
        .atMost(Duration.ofSeconds(5))
        .until(() -> {
          ask();
          return llm.calls().size() > AgentFixture.FAILURE_THRESHOLD;
        });

    assertThat(agent.circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
  }

  @Test
  void anUnconfiguredClientIsReportedWithoutTouchingTheCircuit() {
    llm.unconfigured();
    agent.circuitBreaker.transitionToOpenState();

    AgentResult<Greeting> result = ask();

    assertThat(result)
        .isEqualTo(new AgentResult.Unavailable<>("the AI service is not configured", false));
    assertThat(llm.calls()).isEmpty();
    assertThat(agent.circuitBreaker.getMetrics().getNumberOfNotPermittedCalls()).isZero();
    assertThat(agent.calls(OPERATION, "not_configured")).isOne();
  }

  @Test
  void injectedFaultsTakeThePathOfRealOnes() {
    llm.answer(new Greeting("never sent"));
    agent.faults.inject(FaultInjector.Fault.OUTAGE);
    askTimes(AgentFixture.FAILURE_THRESHOLD);

    assertThat(llm.calls()).isEmpty();
    assertThat(agent.calls(OPERATION, "server_error")).isEqualTo(AgentFixture.FAILURE_THRESHOLD);
    assertThat(agent.gateway.status().state()).isEqualTo(AgentStatus.State.DEGRADED);
    assertThat(agent.gateway.status().faultInjection()).isEqualTo(FaultInjector.Fault.OUTAGE);
  }

  @Test
  void statusStartsOnlineWithoutAFailure() {
    AgentStatus status = agent.gateway.status();

    assertThat(status.state()).isEqualTo(AgentStatus.State.ONLINE);
    assertThat(status.model()).isEqualTo("scripted");
    assertThat(status.lastFailure()).isNull();
    assertThat(status.faultInjection()).isEqualTo(FaultInjector.Fault.NONE);
  }

  @Test
  void statusRemembersTheLastFailure() {
    llm.fail(Greeting.class, new LlmException(LlmException.Kind.REFUSED, "no"));
    llm.answer(new Greeting("Hello!"));
    askTimes(2);

    assertThat(agent.gateway.status().lastFailure())
        .isEqualTo(
            new AgentStatus.Failure(
                OPERATION, "the AI declined to answer this request", AgentFixture.NOW));
  }

  @Test
  void statusIsOffWithoutAConfiguredClient() {
    llm.unconfigured();

    assertThat(agent.gateway.status().state()).isEqualTo(AgentStatus.State.OFF);
  }

  @Test
  void timesCallsByOperationAndOutcome() {
    llm.answer(new Greeting("Hello!"));
    ask();

    assertThat(
            agent
                .meters
                .get("waypoint.agent.call.duration")
                .tags("operation", OPERATION, "outcome", "answered")
                .timer()
                .count())
        .isOne();
  }

  @Test
  void theStandInForAMissingLlmNeverBreaksACaller() {
    agent.close();
    agent = AgentFixture.around(new UnconfiguredLlmClient("The AI features are switched off"));

    assertThatCode(this::ask).doesNotThrowAnyException();
    assertThat(agent.gateway.status().model()).isEqualTo("none");
  }

  private AgentResult<Greeting> ask() {
    return agent.gateway.ask(OPERATION, PROMPT, Greeting.class);
  }

  private void askTimes(int times) {
    for (int i = 0; i < times; i++) {
      ask();
    }
  }

  private void restartWith(Duration deadline, Duration openDuration) {
    agent.close();
    agent = AgentFixture.around(llm, deadline, openDuration);
  }
}
