package io.github.megocs.waypoint.learner;

import io.github.resilience4j.ratelimiter.RateLimiter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Collection;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Registers a learner together with the key to their data. Both or neither: a learner stored
 * without a key could never be opened.
 *
 * <p>Registering is the one change anybody can make, so it is limited. The limit is a backstop that
 * keeps the database from growing without bound, not protection against abuse: it is one limit for
 * all callers of this instance, so a single caller can use it up for everyone. Limiting each client
 * belongs at the ingress, because behind a proxy this service cannot trust the addresses it sees.
 */
@Service
class LearnerRegistration {

  private final LearnerService learners;
  private final AccessKeys accessKeys;
  private final RateLimiter limiter;
  private final Counter rejections;
  private final TransactionOperations transaction;

  LearnerRegistration(
      LearnerService learners,
      AccessKeys accessKeys,
      RateLimiter registrationLimiter,
      MeterRegistry meters,
      TransactionOperations transaction) {
    this.learners = learners;
    this.accessKeys = accessKeys;
    this.limiter = registrationLimiter;
    this.rejections = meters.counter("waypoint.registration.rejections");
    this.transaction = transaction;
  }

  record Registered(AccessKey accessKey, Learner learner) {}

  /**
   * @throws RegistrationLimitException when too many learners registered in the current period
   */
  Registered register(String displayName, int weeklyHours, Collection<LearnerSkill> skills) {
    if (!limiter.acquirePermission()) {
      rejections.increment();
      throw new RegistrationLimitException(limiter.getRateLimiterConfig().getLimitRefreshPeriod());
    }
    return transaction.execute(status -> {
      Learner learner = learners.register(displayName, weeklyHours, skills);
      return new Registered(accessKeys.issueTo(learner.id()), learner);
    });
  }
}
