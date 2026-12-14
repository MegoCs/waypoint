package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

@ApiTest
@TestPropertySource(properties = "waypoint.registration.limit-per-minute=2")
class RegistrationLimitApiTest {

  @Autowired private ApiClient api;
  @Autowired private JdbcClient jdbc;

  @Test
  void registrationsOverTheLimitAreAskedToComeBackLater() {
    String ada = api.registerAda();
    api.registerAda();

    assertThat(api.post("/learners", "{ \"displayName\": \"Grace\", \"weeklyHours\": 8 }"))
        .hasStatus(429)
        .hasHeader(HttpHeaders.RETRY_AFTER, "60")
        .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
        .bodyJson()
        .isStrictlyEqualTo(
            """
            {
              "type": "about:blank", "title": "Too Many Requests", "status": 429,
              "detail": "Too many learners are registering at the moment. Please try again shortly.",
              "instance": "/api/v1/learners"
            }
            """);

    assertThat(jdbc.sql("select count(*) from learner").query(Integer.class).single()).isEqualTo(2);
    assertThat(api.get(ada)).as("learners who are already registered").hasStatusOk();
  }
}
