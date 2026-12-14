package io.github.megocs.waypoint;

import org.springframework.boot.SpringApplication;
import org.springframework.util.StringUtils;

/**
 * Runs the service against a throwaway Testcontainers database: {@code ./mvnw
 * spring-boot:test-run}.
 */
public class TestWaypointApplication {

  /** Without this, the database of {@code compose.yaml} would be started and used as well. */
  private static final String NO_DOCKER_COMPOSE = "--spring.docker.compose.enabled=false";

  public static void main(String[] args) {
    SpringApplication.from(WaypointApplication::main)
        .with(TestcontainersConfiguration.class)
        .run(StringUtils.addStringToArray(args, NO_DOCKER_COMPOSE));
  }
}
