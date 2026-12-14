package io.github.megocs.waypoint.learner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNoException;

import io.github.megocs.waypoint.TestcontainersConfiguration;
import io.github.megocs.waypoint.goal.GoalCatalogs;
import io.github.megocs.waypoint.skill.SkillGraphs;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

/** A learner's key from being issued to being checked, down to storage. */
@JdbcTest
@Import({
  TestcontainersConfiguration.class,
  JdbcLearnerRepository.class,
  JdbcAccessKeyRepository.class
})
class LearnerRegistrationTest {

  @Autowired private LearnerRepository learners;
  @Autowired private AccessKeyRepository keys;
  @Autowired private TransactionOperations transaction;
  @Autowired private ApplicationEventPublisher events;
  @Autowired private JdbcClient jdbc;

  private AccessKeys accessKeys;

  @BeforeEach
  void setUp() {
    accessKeys = new AccessKeys(keys, learners);
  }

  @Test
  void theIssuedKeyOpensTheLearner() {
    var ada = register("Ada");

    assertThatNoException()
        .isThrownBy(() -> accessKeys.verify(ada.learner().id(), ada.accessKey()));
  }

  @Test
  void anotherLearnersKeyDoesNotOpenTheLearner() {
    var ada = register("Ada");
    var grace = register("Grace");

    assertThatExceptionOfType(WrongAccessKeyException.class)
        .isThrownBy(() -> accessKeys.verify(ada.learner().id(), grace.accessKey()));
  }

  @Test
  void aLearnerWithoutAKeyCannotBeOpened() {
    var ada = register("Ada");
    jdbc.sql("delete from learner_access_key").update();

    assertThatExceptionOfType(WrongAccessKeyException.class)
        .isThrownBy(() -> accessKeys.verify(ada.learner().id(), ada.accessKey()));
  }

  @Test
  void anUnknownLearnerIsNotFoundWhateverTheKey() {
    var ada = register("Ada");

    assertThatExceptionOfType(LearnerNotFoundException.class)
        .isThrownBy(() -> accessKeys.verify(UUID.randomUUID(), ada.accessKey()));
  }

  @Test
  void deletingALearnerDeletesTheirKeyAndNoOther() {
    var ada = register("Ada");
    var grace = register("Grace");

    learners.deleteById(ada.learner().id());

    assertThat(keys.findHash(ada.learner().id())).isEmpty();
    assertThat(keys.findHash(grace.learner().id())).isPresent();
  }

  /** Runs without the test's own transaction, because rolling back is what it is about. */
  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void aLearnerIsNotStoredWhenTheirKeyCannotBe() {
    accessKeys = new AccessKeys(new UnavailableKeys(), learners);

    assertThatIllegalStateException().isThrownBy(() -> register("Keyless"));

    assertThat(
            jdbc.sql("select count(*) from learner where display_name = 'Keyless'")
                .query(Integer.class)
                .single())
        .isZero();
  }

  private static class UnavailableKeys implements AccessKeyRepository {

    @Override
    public void insert(UUID learnerId, byte[] keyHash) {
      throw new IllegalStateException("The key cannot be stored");
    }

    @Override
    public Optional<byte[]> findHash(UUID learnerId) {
      return Optional.empty();
    }
  }

  private LearnerRegistration.Registered register(String name) {
    var service =
        new LearnerService(
            learners,
            SkillGraphs.REAL,
            (goal, knownSkills) -> {
              throw new AssertionError("Registering needs no goal");
            },
            GoalCatalogs.REAL,
            events,
            transaction,
            Clock.systemUTC());
    return new LearnerRegistration(service, accessKeys, transaction).register(name, 6, List.of());
  }
}
