package io.github.megocs.waypoint;

import java.time.Clock;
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

  /** One injectable clock so that time-dependent logic (schedules, audit columns) is testable. */
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }
}
