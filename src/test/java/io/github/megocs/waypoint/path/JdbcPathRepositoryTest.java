package io.github.megocs.waypoint.path;

import static io.github.megocs.waypoint.path.StepDrafts.advice;
import static io.github.megocs.waypoint.path.StepDrafts.draft;
import static io.github.megocs.waypoint.skill.Proficiency.BEGINNER;
import static io.github.megocs.waypoint.skill.Proficiency.INTERMEDIATE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import io.github.megocs.waypoint.TestcontainersConfiguration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@JdbcTest
@ImportAutoConfiguration(JacksonAutoConfiguration.class)
@Import({TestcontainersConfiguration.class, JdbcPathRepository.class})
class JdbcPathRepositoryTest {

  private static final Instant NOW = Instant.parse("2026-12-14T09:00:00.123456Z");

  private static final StepDraft JAVA_BEGINNER = draft("Java", BEGINNER, 15);
  private static final StepDraft JAVA_INTERMEDIATE = draft("Java", INTERMEDIATE, 45);
  private static final StepDraft DOCKER_BEGINNER = draft("Docker", BEGINNER, 10);

  @Autowired private PathRepository paths;
  @Autowired private JdbcClient jdbc;
  @Autowired private PlatformTransactionManager transactionManager;

  private final UUID learnerId = UUID.randomUUID();

  @BeforeEach
  void insertLearner() {
    jdbc.sql(
            """
            insert into learner (id, display_name, weekly_hours, created_at, updated_at)
            values (:id, 'Ada', 6, now(), now())
            """)
        .param("id", learnerId)
        .update();
  }

  @Test
  void aPathSurvivesStorageWithItsGuidance() {
    LearningPath path = newPath(JAVA_BEGINNER, JAVA_INTERMEDIATE, DOCKER_BEGINNER);
    path.complete(path.steps().getFirst().id(), NOW);
    path.tailor(Map.of(DOCKER_BEGINNER.key(), advice(30, "“Façade” → C#’s façade")), NOW);

    paths.save(path);

    assertThat(load()).usingRecursiveComparison().withStrictTypeChecking().isEqualTo(path);
  }

  @Test
  void aLearnerWithoutAPathHasNone() {
    assertThat(paths.findByLearnerId(learnerId)).isEmpty();
    assertThat(paths.findByLearnerIdForUpdate(learnerId)).isEmpty();
  }

  @Test
  void savingAgainKeepsTheOrderAfterStepsMoved() {
    paths.save(newPath(JAVA_BEGINNER, JAVA_INTERMEDIATE, DOCKER_BEGINNER));
    LearningPath path = load();
    UUID docker = path.steps().getLast().id();

    path.complete(docker, NOW);
    paths.save(path);

    assertThat(load().steps()).isEqualTo(path.steps()).first().extracting("id").isEqualTo(docker);
  }

  @Test
  void aStepThatWasRemovedCanBePlannedAgain() {
    paths.save(newPath(JAVA_BEGINNER, DOCKER_BEGINNER));
    replanAndSave("Requirement removed: Docker", JAVA_BEGINNER);

    replanAndSave("Requirement set: Docker at Beginner", JAVA_BEGINNER, DOCKER_BEGINNER);

    assertThat(load().revision()).isEqualTo(3);
    assertThat(load().steps())
        .extracting(PathStep::key)
        .containsExactly(JAVA_BEGINNER.key(), DOCKER_BEGINNER.key());
  }

  @Test
  void aReopenedStepReplacesTheFinishedOneInASingleSave() {
    // The new row has the same path, skill and level as the one it replaces, which are unique.
    paths.save(newPath(JAVA_BEGINNER, DOCKER_BEGINNER));
    LearningPath path = load();
    UUID finishedId = path.complete(path.steps().getFirst().id(), NOW).id();
    paths.save(path);

    replanAndSave("Profile updated: Java removed", JAVA_BEGINNER, DOCKER_BEGINNER);

    assertThat(load().finishedSteps()).isEmpty();
    assertThat(load().steps()).hasSize(2).extracting(PathStep::id).doesNotContain(finishedId);
  }

  @Test
  void aPathCanLoseAllItsSteps() {
    paths.save(newPath(JAVA_BEGINNER, DOCKER_BEGINNER));

    replanAndSave("Profile updated: everything is known");

    assertThat(load().steps()).isEmpty();
  }

  @Test
  void everyChangeIsStoredOnceAndReadBackNewestFirst() {
    LearningPath path = newPath(JAVA_BEGINNER);
    paths.save(path);
    path.complete(path.steps().getFirst().id(), NOW);
    path.replan(List.of(DOCKER_BEGINNER), "Goal changed", UUID::randomUUID, NOW);
    paths.save(path);
    paths.save(path); // nothing new to append

    assertThat(paths.findRecentChanges(path.id(), 10))
        .containsExactly(
            PathChange.ofStep(
                2, PathChange.Kind.STEP_ADDED, DOCKER_BEGINNER.key(), "Goal changed", NOW),
            PathChange.ofStep(
                1, PathChange.Kind.STEP_COMPLETED, JAVA_BEGINNER.key(), "Marked as done", NOW),
            PathChange.ofPath(1, PathChange.Kind.PATH_CREATED, "Path created (1 steps)", NOW));
    assertThat(paths.findRecentChanges(path.id(), 2))
        .extracting(PathChange::kind)
        .containsExactly(PathChange.Kind.STEP_ADDED, PathChange.Kind.STEP_COMPLETED);
  }

  @Test
  void aLearnerHasAtMostOnePath() {
    paths.save(newPath(JAVA_BEGINNER));

    assertThatExceptionOfType(DuplicateKeyException.class)
        .isThrownBy(() -> paths.save(newPath(JAVA_BEGINNER)));
  }

  @Test
  void deletingTheLearnerDeletesThePathItsStepsAndItsHistory() {
    paths.save(newPath(JAVA_BEGINNER, DOCKER_BEGINNER));

    deleteLearner();

    for (String table : List.of("learning_path", "path_step", "path_change")) {
      assertThat(jdbc.sql("select count(*) from " + table).query(Integer.class).single())
          .as("rows in %s", table)
          .isZero();
    }
  }

  /** Runs outside the test's own transaction because a lock only shows between two real ones. */
  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void aPathLoadedForUpdateIsLockedUntilTheTransactionEnds() {
    var transaction = new TransactionTemplate(transactionManager);
    var otherTransaction = new TransactionTemplate(transactionManager);
    otherTransaction.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
    try {
      transaction.executeWithoutResult(status -> paths.save(newPath(JAVA_BEGINNER)));

      transaction.executeWithoutResult(status -> {
        assertThat(paths.findByLearnerIdForUpdate(learnerId)).isPresent();
        assertThat(otherTransaction.<Boolean>execute(other -> canLockPath())).isFalse();
      });

      assertThat(otherTransaction.<Boolean>execute(status -> canLockPath())).isTrue();
    } finally {
      deleteLearner();
    }
  }

  private boolean canLockPath() {
    return jdbc.sql("select id from learning_path where learner_id = :id for update skip locked")
        .param("id", learnerId)
        .query(UUID.class)
        .optional()
        .isPresent();
  }

  private LearningPath newPath(StepDraft... drafts) {
    LearningPath path = LearningPath.start(UUID.randomUUID(), learnerId, NOW);
    path.replan(List.of(drafts), "Path created", UUID::randomUUID, NOW);
    return path;
  }

  private void replanAndSave(String reason, StepDraft... drafts) {
    LearningPath path = load();
    path.replan(List.of(drafts), reason, UUID::randomUUID, NOW);
    paths.save(path);
  }

  private LearningPath load() {
    return paths.findByLearnerId(learnerId).orElseThrow();
  }

  private void deleteLearner() {
    jdbc.sql("delete from learner where id = :id").param("id", learnerId).update();
  }
}
