package io.github.megocs.waypoint.agent;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.RequestOptions;
import com.anthropic.core.http.Headers;
import com.anthropic.core.http.HttpClient;
import com.anthropic.core.http.HttpRequest;
import com.anthropic.core.http.HttpResponse;
import com.anthropic.core.http.Interceptor;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
    try {
      AnthropicClient client =
          AnthropicOkHttpClient.builder()
              .fromEnv()
              .timeout(properties.requestTimeout())
              .maxRetries(properties.maxRetries())
              .addInterceptor(Interceptor.syncOnly(AgentConfiguration::requireCredentials))
              .build();
      log.info("Agent features use Claude model {}", properties.model());
      return new AnthropicLlmClient(client, properties);
    } catch (RuntimeException e) {
      log.warn(
          "No Claude credentials found ({}); agent features fall back to rules. "
              + "Run `ant auth login` or set ANTHROPIC_API_KEY to enable them.",
          e.getMessage());
      return new UnconfiguredLlmClient("No AI credentials are configured");
    }
  }

  /**
   * Stops a request that carries no credentials. The SDK neither fails to build nor refuses to send
   * without them, so their absence would come back as "credentials rejected" and look like an
   * outage. Interceptors run after the SDK has added what it found, whatever the source.
   */
  static HttpResponse requireCredentials(
      HttpClient next, HttpRequest request, RequestOptions options) {
    Headers headers = request.headers();
    if (headers.values("X-Api-Key").isEmpty() && headers.values("Authorization").isEmpty()) {
      throw new LlmException(
          LlmException.Kind.NOT_CONFIGURED,
          "No Claude credentials found; run `ant auth login` or set ANTHROPIC_API_KEY");
    }
    return next.execute(request, options);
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
