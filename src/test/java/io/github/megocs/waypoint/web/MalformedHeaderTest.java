package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.TestcontainersConfiguration;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * What the web server does with a request that never reaches Spring. Needs the real server, and a
 * plain socket because HTTP clients refuse to send such a header.
 */
@SpringBootTest(properties = "waypoint.agent.mode=off", webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class MalformedHeaderTest {

  @LocalServerPort private int port;

  @Test
  void aKeyInAHeaderThatCannotBeParsedIsNeitherLoggedNorRepeated(CapturedOutput output)
      throws IOException {
    String response =
        send(
            "GET /api/v1/skills HTTP/1.1\r\n"
                + "Host: localhost\r\n"
                + "Connection: close\r\n"
                + "Authorization: Bearer "
                + ApiClient.KEY_OF_NOBODY
                + "\u0001\r\n\r\n");

    assertThat(response).startsWith("HTTP/1.1 400").doesNotContain(ApiClient.KEY_OF_NOBODY);
    assertThat(output.getAll()).doesNotContain(ApiClient.KEY_OF_NOBODY);
  }

  private String send(String request) throws IOException {
    try (var socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
      socket.getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
      return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
