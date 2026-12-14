package io.github.megocs.waypoint.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.anthropic.backends.AnthropicBackend;
import java.time.Duration;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** What the service knows and says about the LLM before it has made a single call. */
@ExtendWith(OutputCaptureExtension.class)
class AgentConfigurationTest {

  private static final AgentProperties PROPERTIES =
      AgentFixture.properties(Duration.ofSeconds(1), Duration.ofSeconds(1), false);

  @Test
  void startsOnlineWithCredentials(CapturedOutput output) {
    AgentStatus status =
        statusAtStartup(() -> AnthropicBackend.builder().apiKey("test-key").build());

    assertThat(status.state()).isEqualTo(AgentStatus.State.ONLINE);
    assertThat(status.model()).isEqualTo(PROPERTIES.model());
    assertThat(output)
        .contains("Agent features use Claude model " + PROPERTIES.model())
        .doesNotContain("credentials found")
        .doesNotContain("test-key");
  }

  @Test
  void startsOffWithoutCredentials(CapturedOutput output) {
    AgentStatus status = statusAtStartup(CredentialCheckTest::withoutCredentials);

    assertThat(status.state()).isEqualTo(AgentStatus.State.OFF);
    assertThat(status.model()).isEqualTo("none");
    assertThat(output)
        .contains("No usable Claude credentials found")
        .doesNotContain("Agent features use Claude model");
  }

  @Test
  void startsOffAndSaysWhyWhenTheCredentialsCannotBeRead(CapturedOutput output) {
    AgentStatus status =
        statusAtStartup(() -> {
          throw new IllegalStateException("the login file is broken");
        });

    assertThat(status.state()).isEqualTo(AgentStatus.State.OFF);
    assertThat(output).contains("the login file is broken");
  }

  private static AgentStatus statusAtStartup(Supplier<AnthropicBackend> environment) {
    LlmClient llm = AgentConfiguration.claudeClient(PROPERTIES, environment);
    try (var agent = AgentFixture.around(llm)) {
      return agent.gateway.status();
    }
  }
}
