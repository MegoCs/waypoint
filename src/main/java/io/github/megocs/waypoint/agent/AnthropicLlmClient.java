package io.github.megocs.waypoint.agent;

import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicInvalidDataException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.NoCredentialsException;
import com.anthropic.errors.OverloadedException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.errors.UnprocessableEntityException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessage;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Calls Claude through the official SDK using structured outputs, so the response is parsed into
 * the requested record by the SDK rather than by hand.
 *
 * <p>Every SDK failure is translated into an {@link LlmException} with a {@link LlmException.Kind},
 * which is the only failure the rest of the service has to understand.
 */
final class AnthropicLlmClient implements LlmClient {

  private static final Logger log = LoggerFactory.getLogger(AnthropicLlmClient.class);

  private final AnthropicClient client;
  private final AgentProperties properties;
  private volatile boolean credentialsMissing;

  AnthropicLlmClient(AnthropicClient client, AgentProperties properties) {
    this.client = client;
    this.properties = properties;
  }

  @Override
  public <T> T complete(Prompt prompt, Class<T> responseType) {
    StructuredMessageCreateParams.Builder<T> request =
        MessageCreateParams.builder()
            .model(properties.model())
            .maxTokens(properties.maxTokens())
            .outputConfig(responseType, effort())
            .system(prompt.system())
            .addUserMessage(prompt.user());
    if (properties.refusalFallbacks()) {
      // If the model declines a request, let the API answer with another model instead of failing.
      request.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault();
    }

    StructuredMessage<T> message;
    try {
      message = client.beta().messages().create(request.build());
    } catch (RuntimeException e) {
      LlmException failure = translate(e);
      // Credentials are resolved on first use, so this is where their absence shows.
      credentialsMissing = failure.kind() == LlmException.Kind.NOT_CONFIGURED;
      throw failure;
    }

    BetaStopReason stopReason = message.stopReason().orElse(BetaStopReason.END_TURN);
    if (stopReason.equals(BetaStopReason.REFUSAL)) {
      throw new LlmException(LlmException.Kind.REFUSED, "Claude declined the request");
    }
    if (stopReason.equals(BetaStopReason.MAX_TOKENS)) {
      throw new LlmException(
          LlmException.Kind.INVALID_RESPONSE,
          "Claude's answer was cut off at %d tokens".formatted(properties.maxTokens()));
    }

    try {
      T answer =
          message.content().stream()
              .flatMap(block -> block.text().stream())
              .map(text -> text.text())
              .findFirst()
              .orElseThrow(() ->
                  new LlmException(
                      LlmException.Kind.INVALID_RESPONSE, "Claude returned no text content"));
      log.debug(
          "Claude answered {} using {} input and {} output tokens",
          responseType.getSimpleName(),
          message.usage().inputTokens(),
          message.usage().outputTokens());
      return answer;
    } catch (AnthropicInvalidDataException | NullPointerException e) {
      // The SDK reports text that is the JSON literal null with a NullPointerException.
      throw new LlmException(
          LlmException.Kind.INVALID_RESPONSE, "Claude's answer did not match the schema", e);
    }
  }

  private BetaOutputConfig.Effort effort() {
    return switch (properties.effort()) {
      case LOW -> BetaOutputConfig.Effort.LOW;
      case MEDIUM -> BetaOutputConfig.Effort.MEDIUM;
      case HIGH -> BetaOutputConfig.Effort.HIGH;
    };
  }

  /** Most specific first; an unknown failure is treated as a server error. */
  private static LlmException translate(RuntimeException e) {
    return switch (e) {
      case LlmException alreadyTranslated -> alreadyTranslated;
      case NoCredentialsException noCredentials ->
          new LlmException(
              LlmException.Kind.NOT_CONFIGURED, "No Claude credentials are available", e);
      case UnauthorizedException unauthorized ->
          new LlmException(LlmException.Kind.UNAUTHORIZED, describe(unauthorized), e);
      case PermissionDeniedException denied ->
          new LlmException(LlmException.Kind.UNAUTHORIZED, describe(denied), e);
      case RateLimitException rateLimited ->
          new LlmException(LlmException.Kind.RATE_LIMITED, describe(rateLimited), e);
      case OverloadedException overloaded ->
          new LlmException(LlmException.Kind.OVERLOADED, describe(overloaded), e);
      case BadRequestException badRequest ->
          new LlmException(LlmException.Kind.REQUEST_REJECTED, describe(badRequest), e);
      case UnprocessableEntityException unprocessable ->
          new LlmException(LlmException.Kind.REQUEST_REJECTED, describe(unprocessable), e);
      case AnthropicServiceException service when service.statusCode() >= 500 ->
          new LlmException(LlmException.Kind.SERVER_ERROR, describe(service), e);
      case AnthropicServiceException service ->
          new LlmException(LlmException.Kind.REQUEST_REJECTED, describe(service), e);
      case AnthropicIoException io when isTimeout(io) ->
          new LlmException(LlmException.Kind.TIMEOUT, "The request to Claude timed out", e);
      case AnthropicIoException io ->
          new LlmException(
              LlmException.Kind.CONNECTION, "Could not reach Claude: " + io.getMessage(), e);
      case AnthropicInvalidDataException invalid ->
          new LlmException(
              LlmException.Kind.INVALID_RESPONSE, "Claude's response could not be read", e);
      default ->
          new LlmException(LlmException.Kind.SERVER_ERROR, "Unexpected failure calling Claude", e);
    };
  }

  private static boolean isTimeout(Throwable e) {
    for (Throwable cause = e; cause != null; cause = cause.getCause()) {
      if (cause instanceof SocketTimeoutException || cause instanceof InterruptedIOException) {
        return true;
      }
    }
    return false;
  }

  private static String describe(AnthropicServiceException e) {
    return "Claude answered HTTP %d%s"
        .formatted(e.statusCode(), e.apiMessage().map(message -> ": " + message).orElse(""));
  }

  @Override
  public boolean isConfigured() {
    return !credentialsMissing;
  }

  @Override
  public String model() {
    return properties.model();
  }
}
