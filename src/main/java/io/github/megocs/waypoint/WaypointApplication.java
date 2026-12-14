package io.github.megocs.waypoint;

import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@ConfigurationPropertiesScan
public class WaypointApplication {

  public static void main(String[] args) {
    SpringApplication.run(WaypointApplication.class, args);
  }

  /**
   * One injectable clock so that time-dependent logic (schedules, audit columns) is testable. It
   * ticks in microseconds, the precision PostgreSQL stores, so that a time reads the same before
   * and after it was saved.
   */
  @Bean
  Clock clock() {
    return Clock.tick(Clock.systemUTC(), Duration.of(1, ChronoUnit.MICROS));
  }
}
