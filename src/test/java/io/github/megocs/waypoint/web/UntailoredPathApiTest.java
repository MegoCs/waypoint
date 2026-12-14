package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.agent.LlmException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** A client can show the plan at once and have it tailored in a second request. */
@ApiTest
class UntailoredPathApiTest {

  @Autowired private ApiClient api;
  @Autowired private FakeLlmClient llm;

  private String ada;

  @BeforeEach
  void learnerWithAGoal() {
    llm.recover();
    ada = api.registerAda();
    api.setFreeTextGoal(ada);
  }

  @AfterEach
  void recoverTheLlm() {
    llm.recover();
  }

  @Test
  void tailorFalseAnswersWithoutAskingTheCoach() {
    // A coach that was asked would fail, and the notice would say so.
    llm.failWith(LlmException.Kind.OVERLOADED);

    assertThat(api.post(ada + "/path?tailor=false"))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying("$.notice", it -> assertThat(it).isNull())
        .hasPathSatisfying(
            "$.steps[*].guidance.source",
            it -> assertThat(it).asArray().isNotEmpty().containsOnly("RULES"));

    llm.recover();
    assertThat(api.post(ada + "/path/tailoring"))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying(
            "$.steps[*].guidance.source",
            it -> assertThat(it).asArray().isNotEmpty().containsOnly("AGENT"));
  }

  @Test
  void aTailorValueThatIsNotABooleanIsABadRequest() {
    assertThat(api.post(ada + "/path?tailor=later")).hasStatus(400);
  }
}
