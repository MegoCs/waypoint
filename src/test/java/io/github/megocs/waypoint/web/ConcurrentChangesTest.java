package io.github.megocs.waypoint.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.megocs.waypoint.learner.LearnerService;
import io.github.megocs.waypoint.learner.LearnerSkill;
import io.github.megocs.waypoint.skill.Proficiency;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionOperations;

/** Requests that overtake each other, made to do so reliably by holding a lock in the test. */
@ApiTest
class ConcurrentChangesTest {

  @Autowired private ApiClient api;
  @Autowired private FakeLlmClient llm;
  @Autowired private LearnerService learners;
  @Autowired private JdbcClient jdbc;
  @Autowired private TransactionOperations transaction;

  private String ada;
  private UUID adasId;

  @BeforeEach
  void learnerWithAPath() {
    llm.recover();
    ada = api.registerAda();
    adasId = UUID.fromString(ada.substring(ada.lastIndexOf('/') + 1));
    api.setFreeTextGoal(ada);
    api.post(ada + "/path");
  }

  @Test
  void losingARaceOnTheProfileIsAConflict() {
    MvcTestResult overtaken =
        overtake(
            () -> api.put(ada, "{ \"displayName\": \"Ada L.\", \"weeklyHours\": 10 }"),
            this::learnJava);

    assertThat(overtaken)
        .hasStatus(409)
        .bodyJson()
        .extractingPath("$.detail")
        .asString()
        .contains("was changed by another request");
  }

  @Test
  void pathIsPlannedFromTheProfileAsItIsAfterWaitingForIt() {
    MvcTestResult overtaken = overtake(() -> api.post(ada + "/path"), this::learnJava);

    assertThat(overtaken)
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.steps[*].skillName")
        .asArray()
        .containsExactly("Docker");
  }

  private void learnJava() {
    learners.rateSkill(
        adasId, new LearnerSkill(Skills.JAVA, Proficiency.INTERMEDIATE, BigDecimal.ONE));
  }

  /** Sends a request that runs into the locks of {@code change} and waits until it commits. */
  private MvcTestResult overtake(Supplier<MvcTestResult> request, Runnable change) {
    CompletableFuture<MvcTestResult> waiting =
        transaction.execute(status -> {
          change.run();
          var sent = CompletableFuture.supplyAsync(request);
          await().until(this::someoneWaitsForALock);
          return sent;
        });
    return waiting.join();
  }

  private boolean someoneWaitsForALock() {
    return jdbc.sql("select exists (select from pg_stat_activity where wait_event_type = 'Lock')")
        .query(Boolean.class)
        .single();
  }
}
