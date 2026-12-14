package io.github.megocs.waypoint.learner;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.resilience4j.ratelimiter.RateLimiter;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;

class RegistrationConfigurationTest {

  private final ApplicationContextRunner service =
      new ApplicationContextRunner().withUserConfiguration(Registration.class);

  @EnableConfigurationProperties(RegistrationProperties.class)
  @Import(RegistrationConfiguration.class)
  static class Registration {}

  @Test
  void acceptsSixtyRegistrationsPerMinuteUnlessToldOtherwise() {
    service.run(context -> assertThat(limitOf(context.getBean(RateLimiter.class))).isEqualTo(60));
  }

  @Test
  void acceptsAsManyRegistrationsPerMinuteAsConfiguredAndNeverWaits() {
    service
        .withPropertyValues("waypoint.registration.limit-per-minute=5")
        .run(context -> {
          RateLimiter limiter = context.getBean(RateLimiter.class);
          assertThat(limitOf(limiter)).isEqualTo(5);
          assertThat(limiter.getRateLimiterConfig().getLimitRefreshPeriod())
              .isEqualTo(Duration.ofMinutes(1));
          assertThat(limiter.getRateLimiterConfig().getTimeoutDuration()).isZero();
        });
  }

  @Test
  void aLimitThatWouldAcceptNobodyStopsTheStart() {
    service
        .withPropertyValues("waypoint.registration.limit-per-minute=0")
        .run(context ->
            assertThat(context)
                .hasFailed()
                .getFailure()
                .hasStackTraceContaining("must be greater than or equal to 1"));
  }

  private static int limitOf(RateLimiter limiter) {
    return limiter.getRateLimiterConfig().getLimitForPeriod();
  }
}
