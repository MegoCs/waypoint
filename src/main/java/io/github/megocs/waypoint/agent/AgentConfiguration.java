package io.github.megocs.waypoint.agent;

import com.anthropic.backends.AnthropicBackend;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class AgentConfiguration {

  private static final Logger log = LoggerFactory.getLogger(AgentConfiguration.class);

  /**
   * The Claude client, or a stand-in when the LLM is switched off or no credentials can be found.
   * Credentials come from the environment the way the SDK resolves them ({@code ANTHROPIC_API_KEY},
   * {@code ANTHROPIC_AUTH_TOKEN} or an {@code ant auth login} profile); none are read from
   * application configuration, so none can end up in a config file.
   */
  @Bean
  LlmClient llmClient(AgentProperties properties) {
    if (properties.mode() == AgentProperties.Mode.OFF) {
      log.info("Agent features are switched off (waypoint.agent.mode=off); using rules only");
      return new UnconfiguredLlmClient("The AI features are switched off");
    }
    return claudeClient(properties, AnthropicBackend::fromEnv);
  }

  /**
   * Looks for credentials right away, so that the agent status is correct before the first call.
   *
   * @param environment where credentials may come from
   */
  static LlmClient claudeClient(
      AgentProperties properties, Supplier<AnthropicBackend> environment) {
    try {
      if (!CredentialCheck.findsCredentials(environment.get())) {
        return withoutCredentials("neither an API key nor a login");
      }
      AnthropicClient client =
          AnthropicOkHttpClient.builder()
              .fromEnv()
              .timeout(properties.requestTimeout())
              .maxRetries(properties.maxRetries())
              .build();
      log.info("Agent features use Claude model {}", properties.model());
      return new AnthropicLlmClient(client, properties);
    } catch (RuntimeException e) {
      return withoutCredentials(String.valueOf(e.getMessage()));
    }
  }

  private static LlmClient withoutCredentials(String reason) {
    log.warn(
        "No usable Claude credentials found ({}); agent features fall back to rules. "
            + "Run `ant auth login` or set ANTHROPIC_API_KEY to enable them.",
        reason);
    return new UnconfiguredLlmClient("No AI credentials are configured");
  }

  /** Opens after a run of failed calls so that an outage costs one timeout, not one per request. */
  @Bean
  CircuitBreaker agentCircuitBreaker(AgentProperties properties) {
    int threshold = properties.circuitBreaker().failureThreshold();
    return CircuitBreaker.of(
        "agent",
        CircuitBreakerConfig.custom()
            .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
            .slidingWindowSize(threshold)
            .minimumNumberOfCalls(threshold)
            .failureRateThreshold(100)
            .waitDurationInOpenState(properties.circuitBreaker().openDuration())
            .permittedNumberOfCallsInHalfOpenState(1)
            .build());
  }

  /** LLM calls block on the network for seconds; virtual threads make that cheap. */
  @Bean(destroyMethod = "close")
  ExecutorService agentExecutor() {
    return Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("agent-", 0).factory());
  }
}
