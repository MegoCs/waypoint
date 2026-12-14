package io.github.megocs.waypoint.learner;

import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class RegistrationConfiguration {

  /** Never waits: holding on to requests over the limit would only pile them up. */
  @Bean
  RateLimiter registrationLimiter(RegistrationProperties properties) {
    return RateLimiter.of(
        "registration",
        RateLimiterConfig.custom()
            .limitForPeriod(properties.limitPerMinute())
            .limitRefreshPeriod(Duration.ofMinutes(1))
            .timeoutDuration(Duration.ZERO)
            .build());
  }
}
