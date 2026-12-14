package io.github.megocs.waypoint.service;

import io.github.megocs.waypoint.TestcontainersConfiguration;
import io.github.megocs.waypoint.agent.ScriptedLlmClient;
import io.github.megocs.waypoint.learner.LearnerService;
import io.github.megocs.waypoint.learner.LearnerSkill;
import io.github.megocs.waypoint.path.PathService;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

/**
 * The application services with a real database and everything of the agent layer except the LLM
 * itself, which each test scripts. The agent mode is off so that no real client is even built.
 */
@SpringBootTest(properties = "waypoint.agent.mode=off")
@Import({TestcontainersConfiguration.class, ServiceIntegrationTest.ScriptedLlm.class})
abstract class ServiceIntegrationTest {

  static final int JAVA = 56;
  static final int SPRING_BOOT = 80;
  static final int CSHARP = 91;
  static final int DOCKER = 13;
  static final int KUBERNETES = 88;
  static final int GIT = 233;
  static final int GOLANG = 52;

  @Autowired ScriptedLlmClient llm;
  @Autowired LearnerService learners;
  @Autowired PathService paths;
  @Autowired private CircuitBreaker circuitBreaker;

  @TestConfiguration(proxyBeanMethods = false)
  static class ScriptedLlm {

    @Bean
    @Primary
    ScriptedLlmClient scriptedLlmClient() {
      return new ScriptedLlmClient();
    }
  }

  @BeforeEach
  void startWithAHealthyLlm() {
    llm.reset();
    circuitBreaker.reset();
  }

  /** Someone with one advanced skill that the Java template does not ask for. */
  UUID registerCsharpDeveloper() {
    return learners.register("Ada", 10, List.of(skill(CSHARP, Proficiency.ADVANCED))).id();
  }

  UUID registerWithJavaBackendGoal() {
    UUID learnerId = registerCsharpDeveloper();
    learners.setGoalFromTemplate(learnerId, "backend-java");
    return learnerId;
  }

  static LearnerSkill skill(int skillId, Proficiency level) {
    return new LearnerSkill(skillId, level, BigDecimal.ONE);
  }
}
