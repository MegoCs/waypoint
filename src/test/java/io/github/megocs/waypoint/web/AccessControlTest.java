package io.github.megocs.waypoint.web;

import static io.github.megocs.waypoint.web.ApiClient.body;
import static io.github.megocs.waypoint.web.ApiClient.read;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Who may open a learner: the holder of that learner's key and nobody else. */
@ApiTest
@ExtendWith(OutputCaptureExtension.class)
class AccessControlTest {

  /**
   * Every route that needs no key. A new route belongs here only if it shows and changes nobody's
   * data; {@link #everyOtherRouteNeedsAKey} refuses all others.
   */
  private static final Set<String> OPEN_ROUTES =
      Set.of(
          "POST /api/v1/learners",
          "GET /api/v1/skills",
          "GET /api/v1/goal-templates",
          "GET /api/v1/agent");

  @Autowired private ApiClient api;
  @Autowired private MockMvcTester mvc;
  @Autowired private FakeLlmClient llm;
  @Autowired private JdbcClient jdbc;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  private RequestMappingHandlerMapping routes;

  private String ada;

  @BeforeEach
  void registerAda() {
    llm.recover();
    ada = api.registerAda();
  }

  @Test
  void aRequestWithoutCredentialsIsAskedForThem() {
    assertThat(mvc.get().uri("/api/v1" + ada))
        .hasStatus(401)
        .hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
        .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
        .bodyJson()
        .isStrictlyEqualTo(
            """
            {
              "type": "about:blank", "title": "Unauthorized", "status": 401,
              "detail": "Send the learner's access key in the header 'Authorization: Bearer <accessKey>'.",
              "instance": "/api/v1%s"
            }
            """
                .formatted(ada));
  }

  @ParameterizedTest
  @ValueSource(strings = {"Basic YWRhOnNlY3JldA==", "Bearer", "Bearer ", "Bearerwp_", ""})
  void aCredentialThatIsNotABearerTokenCountsAsNone(String authorization) {
    assertThat(getAda(authorization))
        .hasStatus(401)
        .hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
  }

  @Test
  void theKeyOfAnotherLearnerIsRefused() {
    String grace = api.registerAda();

    assertThat(getAda("Bearer " + api.keyOf(grace)))
        .hasStatus(403)
        .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
        .bodyJson()
        .isStrictlyEqualTo(
            """
            {
              "type": "about:blank", "title": "Forbidden", "status": 403,
              "detail": "This access key does not open this learner.", "instance": "/api/v1%s"
            }
            """
                .formatted(ada));
  }

  @ParameterizedTest
  @ValueSource(strings = {"wp_", "not a key", "wp_tooshort", "ж"})
  void aMalformedKeyIsRefusedWithoutRepeatingIt(String malformed) {
    assertThat(getAda("Bearer " + malformed)).hasStatus(403).bodyText().doesNotContain(malformed);
  }

  @Test
  void aKeyThatOnlyContainsTheRightOneIsRefused() {
    assertThat(getAda("Bearer " + api.keyOf(ada) + " ")).hasStatus(403);
    assertThat(getAda("Bearer " + api.keyOf(ada) + "A")).hasStatus(403);
    assertThat(getAda("Bearer " + api.keyOf(ada).toLowerCase(Locale.ROOT))).hasStatus(403);
  }

  @Test
  void theSchemeMayBeWrittenInAnyCase() {
    assertThat(getAda("bearer " + api.keyOf(ada))).hasStatusOk();
  }

  @Test
  void refusedRequestsChangeNothing() {
    assertThat(mvc.delete().uri("/api/v1" + ada)).hasStatus(401);
    assertThat(
            mvc.delete()
                .uri("/api/v1" + ada)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ApiClient.KEY_OF_NOBODY))
        .hasStatus(403);

    assertThat(api.get(ada)).hasStatusOk();
  }

  @Test
  void anUnknownLearnerIsNotFoundWithAnyKeyButNeedsOne() {
    String nobody = "/api/v1/learners/" + UUID.randomUUID();

    assertThat(mvc.get().uri(nobody)).hasStatus(401);
    assertThat(mvc.get().uri(nobody).header(HttpHeaders.AUTHORIZATION, "Bearer " + api.keyOf(ada)))
        .hasStatus(404);
  }

  @Test
  void aPathBelowALearnerThatLeadsNowhereNeedsTheKeyToo() {
    assertThat(mvc.get().uri("/api/v1" + ada + "/nowhere")).hasStatus(401);
    assertThat(api.get(ada + "/nowhere")).hasStatus(404);
  }

  @Test
  void onlyCreationReturnsTheKey() {
    String key = api.keyOf(ada);
    api.setFreeTextGoal(ada);
    MvcTestResult path = api.post(ada + "/path");

    assertThat(
            List.of(
                path,
                api.get(ada),
                api.put(ada, "{ \"displayName\": \"Ada L.\", \"weeklyHours\": 10 }"),
                api.put(ada + "/skills/" + Skills.JAVA, "{ \"level\": \"BEGINNER\" }"),
                api.delete(ada + "/skills/" + Skills.JAVA),
                api.put(ada + "/goal", "{ \"templateId\": \"backend-java\" }"),
                api.get(ada + "/gap"),
                api.get(ada + "/path"),
                api.post(ada + "/path/tailoring"),
                api.complete(ada, read(api.get(ada + "/path"), "$.progress.nextStepId"))))
        .allSatisfy(result -> {
          assertThat(result).hasStatusOk();
          assertThat(body(result)).doesNotContain(key, "accessKey");
        });
  }

  @Test
  void theDatabaseDoesNotHoldTheKey() {
    String key = api.keyOf(ada);
    List<String> tables =
        jdbc.sql("select table_name from information_schema.tables where table_schema = 'public'")
            .query(String.class)
            .list();

    assertThat(tables).contains("learner", "learner_access_key");
    assertThat(tables).allSatisfy(table -> assertThat(contentOf(table)).doesNotContain(key));
  }

  @Test
  void deletingALearnerDeletesTheirKey() {
    assertThat(keysStoredFor(ada)).isEqualTo(1);

    assertThat(api.delete(ada)).hasStatus(204);

    assertThat(keysStoredFor(ada)).isZero();
  }

  /** At the most talkative level, at which Spring logs headers, bodies and SQL parameters. */
  @Test
  void theKeyDoesNotAppearInTheLog(CapturedOutput output) {
    LoggingSystem logging = LoggingSystem.get(getClass().getClassLoader());
    String learner;
    logging.setLogLevel("org.springframework", LogLevel.TRACE);
    try {
      learner = api.registerAda();
      api.get(learner);
      getAda("Bearer " + api.keyOf(learner));
    } finally {
      logging.setLogLevel("org.springframework", null);
    }

    assertThat(output.getAll())
        .contains("GET \"/api/v1" + learner, "learner_access_key", "RegisteredLearnerView")
        .doesNotContain(api.keyOf(learner));
  }

  /**
   * Walks the registered routes instead of a list of protected ones, so that an endpoint added
   * somewhere the interceptor does not look fails here until someone has thought about it.
   */
  @Test
  void everyOtherRouteNeedsAKey() {
    Set<String> open = new HashSet<>();
    routes
        .getHandlerMethods()
        .forEach((mapping, handler) -> {
          if (!handler.getBeanType().getPackageName().startsWith("io.github.megocs.waypoint")) {
            return;
          }
          assertThat(mapping.getMethodsCondition().getMethods())
              .as("HTTP methods of %s", handler)
              .isNotEmpty();
          for (RequestMethod method : mapping.getMethodsCondition().getMethods()) {
            for (String pattern : mapping.getPatternValues()) {
              if (!asksForCredentials(method.asHttpMethod(), pattern)) {
                open.add(method + " " + pattern);
              }
            }
          }
        });

    assertThat(open).isEqualTo(OPEN_ROUTES);
  }

  private boolean asksForCredentials(HttpMethod method, String pattern) {
    String path = pattern.replaceAll("\\{[^}]+}", UUID.randomUUID().toString());
    return mvc.method(method).uri(path).exchange().getResponse().getStatus() == 401;
  }

  private MvcTestResult getAda(String authorization) {
    return mvc.get()
        .uri("/api/v1" + ada)
        .header(HttpHeaders.AUTHORIZATION, authorization)
        .exchange();
  }

  private String contentOf(String table) {
    return jdbc.sql("select * from " + table).query().listOfRows().stream()
        .map(AccessControlTest::text)
        .toList()
        .toString();
  }

  /** Reads binary columns as text, which is how a key stored by mistake would show. */
  private static String text(Map<String, Object> row) {
    return row.values().stream()
        .map(value ->
            value instanceof byte[] bytes
                ? new String(bytes, StandardCharsets.UTF_8)
                : String.valueOf(value))
        .toList()
        .toString();
  }

  private int keysStoredFor(String learner) {
    return jdbc.sql("select count(*) from learner_access_key where learner_id = :id")
        .param("id", UUID.fromString(learner.substring(learner.lastIndexOf('/') + 1)))
        .query(Integer.class)
        .single();
  }
}
