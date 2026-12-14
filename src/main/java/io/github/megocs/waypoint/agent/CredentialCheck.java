package io.github.megocs.waypoint.agent;

import com.anthropic.backends.AnthropicBackend;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.AnthropicClientImpl;
import com.anthropic.core.ClientOptions;
import com.anthropic.core.RequestOptions;
import com.anthropic.core.http.Headers;
import com.anthropic.core.http.HttpClient;
import com.anthropic.core.http.HttpRequest;
import com.anthropic.core.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Finds out whether the SDK has credentials to send, without using the network.
 *
 * <p>The SDK does not say what it found, builds a client without credentials and even sends its
 * requests. So this lets it send one request to a stand-in for the network, which looks at what
 * arrives and answers nothing. Credentials being there does not mean that Claude accepts them; only
 * a real call can tell.
 */
final class CredentialCheck implements HttpClient {

  /** Where the one request goes that this class makes; any other request was the SDK's own idea. */
  private static final List<String> MODELS_PATH = List.of("v1", "models");

  private boolean requestArrived;
  private boolean credentialsFound;

  private CredentialCheck() {}

  /**
   * @throws RuntimeException when credentials are stored but unusable, such as an expired login
   *     that cannot be refreshed; the message says what is wrong
   */
  static boolean findsCredentials(AnthropicBackend backend) {
    CredentialCheck network = new CredentialCheck();
    ClientOptions.Builder options =
        ClientOptions.builder().fromEnv().httpClient(network).maxRetries(0);
    backend.applyCredentials(network, options);
    AnthropicClient client = new AnthropicClientImpl(options.build());
    try {
      client.models().list();
    } catch (RuntimeException e) {
      if (!network.requestArrived) {
        throw e;
      }
    } finally {
      client.close();
    }
    return network.credentialsFound;
  }

  @Override
  public HttpResponse execute(HttpRequest request, RequestOptions options) {
    Headers headers = request.headers();
    requestArrived = true;
    // An expired login or a workload identity is first exchanged for a token. Reaching that point
    // takes a credential, and failing it here leaves the stored login untouched.
    credentialsFound =
        !request.pathSegments().equals(MODELS_PATH)
            || !headers.values("X-Api-Key").isEmpty()
            || !headers.values("Authorization").isEmpty();
    throw new UnsupportedOperationException("The credential check never uses the network");
  }

  @Override
  public CompletableFuture<HttpResponse> executeAsync(HttpRequest request, RequestOptions options) {
    return CompletableFuture.failedFuture(
        new UnsupportedOperationException("The credential check only makes blocking calls"));
  }

  @Override
  public void close() {}
}
