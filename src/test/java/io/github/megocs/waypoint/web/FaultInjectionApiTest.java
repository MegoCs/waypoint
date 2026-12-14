package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@ApiTest
@TestPropertySource(properties = "waypoint.agent.fault-injection.enabled=true")
class FaultInjectionApiTest {

  @Autowired private ApiClient api;

  @AfterEach
  void liftTheFault() {
    inject("NONE");
  }

  @Test
  void injectedOutageSwitchesToRulesUntilItIsLifted() {
    String ada = api.registerAda();

    assertThat(inject("OUTAGE"))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.faultInjection")
        .isEqualTo("OUTAGE");
    assertGoalInterpretedBy("RULES", api.setFreeTextGoal(ada));

    assertThat(inject("NONE"))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.faultInjection")
        .isEqualTo("NONE");
    assertGoalInterpretedBy("AGENT", api.setFreeTextGoal(ada));
  }

  @Test
  void rejectsAFaultItDoesNotKnow() {
    assertThat(inject("EARTHQUAKE"))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[0].field")
        .isEqualTo("fault");
  }

  private MvcTestResult inject(String fault) {
    return api.put("/agent/fault-injection", "{ \"fault\": \"%s\" }".formatted(fault));
  }

  private static void assertGoalInterpretedBy(String source, MvcTestResult learner) {
    assertThat(learner)
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.goal.analysis.source")
        .isEqualTo(source);
  }
}
