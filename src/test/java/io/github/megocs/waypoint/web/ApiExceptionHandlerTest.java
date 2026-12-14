package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Failures that cannot be provoked through the real API on demand. */
class ApiExceptionHandlerTest {

  private final MockMvcTester mvc =
      MockMvcTester.of(
          List.of(new FailingController()),
          builder -> builder.setControllerAdvice(new ApiExceptionHandler()).build());

  @RestController
  static class FailingController {

    @GetMapping("/bug")
    void bug() {
      throw new IllegalStateException("secret internals");
    }

    @GetMapping("/duplicate")
    void duplicate() {
      throw new DuplicateKeyException("secret internals");
    }

    @GetMapping("/deadlock")
    void deadlock() {
      throw new CannotAcquireLockException("secret internals");
    }
  }

  @Test
  void unexpectedFailureDoesNotLeakInternals() {
    assertThat(mvc.get().uri("/bug"))
        .hasStatus(500)
        .bodyText()
        .contains("Something went wrong on our side")
        .doesNotContain("secret", "IllegalState");
  }

  @ParameterizedTest
  @ValueSource(strings = {"/duplicate", "/deadlock"})
  void databaseConflictAsksTheCallerToRetry(String uri) {
    assertThat(mvc.get().uri(uri))
        .hasStatus(409)
        .bodyText()
        .contains("Reload and try again")
        .doesNotContain("secret");
  }
}
