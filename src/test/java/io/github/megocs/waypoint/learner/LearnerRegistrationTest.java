package io.github.megocs.waypoint.learner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.awaitility.Awaitility.await;

import io.github.megocs.waypoint.TestcontainersConfiguration;
import io.github.megocs.waypoint.goal.GoalCatalogs;
import io.github.megocs.waypoint.skill.SkillGraphs;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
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

  private final MeterRegistry meters = new SimpleMeterRegistry();
  private AccessKeys accessKeys;
  private RateLimiter limiter;

  @BeforeEach
  void setUp() {
    accessKeys = new AccessKeys(keys, learners);
    limiter = limiter(100, Duration.ofMinutes(1));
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

    assertThat(storedLearners("Keyless")).isZero();
  }

  @Test
  void aRegistrationOverTheLimitIsRejectedAndNotStored() {
    limiter = limiter(2, Duration.ofMinutes(1));
    register("Ada");
    register("Grace");

    assertThatExceptionOfType(RegistrationLimitException.class)
        .isThrownBy(() -> register("Linus"))
        .satisfies(e -> assertThat(e.retryAfter()).isEqualTo(Duration.ofMinutes(1)));

    assertThat(storedLearners("Linus")).isZero();
    assertThat(storedLearners("Grace")).isOne();
    assertThat(meters.get("waypoint.registration.rejections").counter().count()).isEqualTo(1);
  }

  @Test
  void registrationsAreAcceptedAgainInTheNextPeriod() {
    limiter = limiter(1, Duration.ofSeconds(1));
    register("Ada");
    assertThatExceptionOfType(RegistrationLimitException.class).isThrownBy(() -> register("Grace"));

    await()
        .pollInSameThread()
        .ignoreException(RegistrationLimitException.class)
        .untilAsserted(
            () -> assertThat(register("Grace").learner().displayName()).isEqualTo("Grace"));
  }

  private static RateLimiter limiter(int limit, Duration period) {
    return RateLimiter.of(
        "test",
        RateLimiterConfig.custom()
            .limitForPeriod(limit)
            .limitRefreshPeriod(period)
            .timeoutDuration(Duration.ZERO)
            .build());
  }

  private int storedLearners(String name) {
    return jdbc.sql("select count(*) from learner where display_name = :name")
        .param("name", name)
        .query(Integer.class)
        .single();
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
    return new LearnerRegistration(service, accessKeys, limiter, meters, transaction)
        .register(name, 6, List.of());
  }
}
