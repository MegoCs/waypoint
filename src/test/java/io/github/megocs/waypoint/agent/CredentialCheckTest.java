package io.github.megocs.waypoint.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anthropic.backends.AnthropicBackend;
import com.anthropic.config.AuthenticationConfig;
import com.anthropic.config.AuthenticationType;
import com.anthropic.config.InMemoryProfileConfigProvider;
import com.anthropic.config.ProfileConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Every backend points at a local server, which must never hear from the check. */
class CredentialCheckTest {

  @TempDir private Path directory;
  private StubAnthropicServer server;

  @BeforeEach
  void startServer() throws IOException {
    server = new StubAnthropicServer();
  }

  @AfterEach
  void nothingWasSent() {
    assertThat(server.hasReceivedRequests()).isFalse();
    server.close();
  }

  @Test
  void findsAnApiKey() {
    assertThat(CredentialCheck.findsCredentials(backend().apiKey("test-key").build())).isTrue();
  }

  @Test
  void findsABearerToken() {
    assertThat(CredentialCheck.findsCredentials(backend().authToken("test-token").build()))
        .isTrue();
  }

  @Test
  void findsAStoredLogin() throws IOException {
    Path login = storeLogin(Instant.now().plus(Duration.ofHours(1)));

    assertThat(CredentialCheck.findsCredentials(loggedInWith(login))).isTrue();
  }

  @Test
  void findsAnExpiredLoginWithoutRefreshingIt() throws IOException {
    Path login = storeLogin(Instant.now().minus(Duration.ofHours(1)));
    String stored = Files.readString(login);

    assertThat(CredentialCheck.findsCredentials(loggedInWith(login))).isTrue();
    assertThat(login).hasContent(stored);
  }

  @Test
  void aLoginProfileNobodyLoggedInToHasNoCredentials() {
    Path missing = directory.resolve("missing.json");

    assertThat(CredentialCheck.findsCredentials(loggedInWith(missing))).isFalse();
  }

  @Test
  void reportsAnExpiredLoginThatCannotBeRefreshed() throws IOException {
    Path login =
        Files.writeString(
            directory.resolve("login.json"),
            "{ \"access_token\": \"test-access\", \"expires_at\": 1 }");

    assertThatThrownBy(() -> CredentialCheck.findsCredentials(loggedInWith(login)))
        .hasMessageContaining("missing 'refresh_token'");
  }

  @Test
  void findsNothingWhenNoSourceHasCredentials() {
    assertThat(CredentialCheck.findsCredentials(withoutCredentials())).isFalse();
  }

  /** A profile that names no login, so that the SDK does not go looking on the host. */
  static AnthropicBackend withoutCredentials() {
    return AnthropicBackend.builder()
        .configurationProvider(InMemoryProfileConfigProvider.of(ProfileConfig.builder().build()))
        .build();
  }

  private AnthropicBackend.Builder backend() {
    return AnthropicBackend.builder().baseUrl(server.baseUrl());
  }

  private AnthropicBackend loggedInWith(Path credentials) {
    AuthenticationConfig login =
        AuthenticationConfig.builder()
            .type(AuthenticationType.USER_OAUTH)
            .clientId("test-client")
            .credentialsPath(credentials.toString())
            .build();
    ProfileConfig profile =
        ProfileConfig.builder().baseUrl(server.baseUrl()).authentication(login).build();
    return AnthropicBackend.builder()
        .configurationProvider(InMemoryProfileConfigProvider.of(profile))
        .build();
  }

  private Path storeLogin(Instant expiresAt) throws IOException {
    return Files.writeString(
        directory.resolve("login.json"),
        """
        { "access_token": "test-access", "refresh_token": "test-refresh", "expires_at": %d }
        """
            .formatted(expiresAt.getEpochSecond()));
  }
}
