package io.github.megocs.waypoint;

import org.springframework.boot.SpringApplication;

/**
 * Runs the service against a throwaway Testcontainers database: {@code ./mvnw
 * spring-boot:test-run}.
 */
public class TestWaypointApplication {

  public static void main(String[] args) {
    SpringApplication.from(WaypointApplication::main)
        .with(TestcontainersConfiguration.class)
        .run(args);
  }
}
