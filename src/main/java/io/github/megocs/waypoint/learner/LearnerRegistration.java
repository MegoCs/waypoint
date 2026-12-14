package io.github.megocs.waypoint.learner;

import java.util.Collection;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Registers a learner together with the key to their data. Both or neither: a learner stored
 * without a key could never be opened.
 */
@Service
class LearnerRegistration {

  private final LearnerService learners;
  private final AccessKeys accessKeys;
  private final TransactionOperations transaction;

  LearnerRegistration(
      LearnerService learners, AccessKeys accessKeys, TransactionOperations transaction) {
    this.learners = learners;
    this.accessKeys = accessKeys;
    this.transaction = transaction;
  }

  record Registered(AccessKey accessKey, Learner learner) {}

  Registered register(String displayName, int weeklyHours, Collection<LearnerSkill> skills) {
    return transaction.execute(status -> {
      Learner learner = learners.register(displayName, weeklyHours, skills);
      return new Registered(accessKeys.issueTo(learner.id()), learner);
    });
  }
}
