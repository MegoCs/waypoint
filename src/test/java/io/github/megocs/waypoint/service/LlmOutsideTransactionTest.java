package io.github.megocs.waypoint.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import io.github.megocs.waypoint.agent.AgentAnswers;
import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalKind;
import io.github.megocs.waypoint.skill.Proficiency;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionOperations;

/**
 * A slow LLM must never hold a database connection or a row lock. The gateway calls the LLM on a
 * thread of its own, where asking Spring for the current transaction always says "none", so these
 * tests look at what a transaction would really cost: a connection taken from the pool while the
 * LLM is thinking.
 */
class LlmOutsideTransactionTest extends ServiceIntegrationTest {

  private static final Goal GOAL = new Goal(GoalKind.STACK, "Learn Java", "");

  @Autowired private DataSource dataSource;
  @Autowired private TransactionOperations transaction;

  private final List<Integer> connectionsInUse = new CopyOnWriteArrayList<>();

  @BeforeEach
  void countConnectionsDuringEveryCall() throws SQLException {
    HikariPoolMXBean pool = dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean();
    llm.during(() -> connectionsInUse.add(pool.getActiveConnections()));
  }

  @Test
  void interpretingAGoalHoldsNoConnection() {
    UUID learnerId = registerCsharpDeveloper();
    llm.answer(AgentAnswers.goal("Java", Map.of(JAVA, Proficiency.BEGINNER)));

    learners.setGoal(learnerId, GOAL);

    assertThat(connectionsInUse).containsExactly(0);
  }

  @Test
  void tailoringHoldsNoConnection() {
    UUID learnerId = registerWithJavaBackendGoal();

    paths.generate(learnerId, true);
    paths.tailor(learnerId);

    assertThat(connectionsInUse).containsExactly(0, 0);
  }

  @Test
  void theCheckWouldNoticeATransaction() {
    UUID learnerId = registerCsharpDeveloper();

    transaction.executeWithoutResult(status -> learners.setGoal(learnerId, GOAL));

    assertThat(connectionsInUse).containsExactly(1);
  }
}
