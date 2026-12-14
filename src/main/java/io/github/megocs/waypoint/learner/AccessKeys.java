package io.github.megocs.waypoint.learner;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Issues and checks the keys that learners' data is protected with. Only hashes are stored: a copy
 * of the database opens nobody's data, and a lost key cannot be recovered.
 */
@Service
public class AccessKeys {

  private final AccessKeyRepository keys;
  private final LearnerRepository learners;
  private final SecureRandom random = new SecureRandom();

  AccessKeys(AccessKeyRepository keys, LearnerRepository learners) {
    this.keys = keys;
    this.learners = learners;
  }

  /** Creates the learner's key, in the caller's transaction. It cannot be read again later. */
  AccessKey issueTo(UUID learnerId) {
    AccessKey key = AccessKey.generate(random);
    keys.insert(learnerId, key.sha256());
    return key;
  }

  /**
   * Returns only if the key is the learner's.
   *
   * @throws LearnerNotFoundException when there is no such learner
   * @throws WrongAccessKeyException when the learner has a different key, or none
   */
  public void verify(UUID learnerId, AccessKey presented) {
    byte[] presentedHash = presented.sha256();
    boolean opens =
        keys.findHash(learnerId)
            .filter(hash -> MessageDigest.isEqual(hash, presentedHash))
            .isPresent();
    if (opens) {
      return;
    }
    if (learners.findById(learnerId).isEmpty()) {
      throw new LearnerNotFoundException(learnerId);
    }
    throw new WrongAccessKeyException();
  }
}
