package io.github.megocs.waypoint.agent;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Plays the Messages API on a local port: gives one canned response and keeps the request. */
final class StubAnthropicServer implements AutoCloseable {

  /** A request as it arrived on the wire. */
  record Received(String path, @Nullable String betaHeader, JsonNode body) {}

  private static final JsonMapper JSON = JsonMapper.shared();

  private final HttpServer server;
  private final CountDownLatch closing = new CountDownLatch(1);
  private volatile int status = 200;
  private volatile String body = "{}";
  private volatile boolean silent;
  private volatile @Nullable Received received;

  StubAnthropicServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", this::handle);
    server.setExecutor(command -> Thread.ofVirtual().start(command));
    server.start();
  }

  String baseUrl() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  void respond(int status, String body) {
    this.status = status;
    this.body = body;
  }

  /** Answers with a message whose only text block is {@code text}. */
  void respondWithText(String stopReason, String text) {
    respond(
        200, message(stopReason, "[{\"type\": \"text\", \"text\": %s}]".formatted(quoted(text))));
  }

  /** Accepts requests but never answers them. */
  void stopResponding() {
    silent = true;
  }

  /** The smallest Messages API response the SDK reads without complaint. */
  static String message(String stopReason, String contentJson) {
    return """
    {
      "id": "msg_test",
      "type": "message",
      "role": "assistant",
      "model": "claude-opus-5-5",
      "content": %s,
      "stop_reason": "%s",
      "stop_sequence": null,
      "usage": { "input_tokens": 120, "output_tokens": 45 }
    }
    """
        .formatted(contentJson, stopReason);
  }

  static String quoted(String text) {
    return JSON.writeValueAsString(text);
  }

  Received received() {
    Received request = received;
    if (request == null) {
      throw new AssertionError("No request arrived");
    }
    return request;
  }

  boolean hasReceivedRequests() {
    return received != null;
  }

  private void handle(HttpExchange exchange) throws IOException {
    try (exchange) {
      received =
          new Received(
              exchange.getRequestURI().getPath(),
              exchange.getRequestHeaders().getFirst("anthropic-beta"),
              JSON.readTree(exchange.getRequestBody()));
      if (silent) {
        closing.await(10, TimeUnit.SECONDS);
        return;
      }
      byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(status, bytes.length);
      exchange.getResponseBody().write(bytes);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Override
  public void close() {
    closing.countDown();
    server.stop(0);
  }
}
