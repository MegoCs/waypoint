package io.github.megocs.waypoint.learner;

import java.util.Optional;
import java.util.UUID;

/** Stores the hashes of access keys. Each method runs in the caller's transaction. */
interface AccessKeyRepository {

  void insert(UUID learnerId, byte[] keyHash);

  /** Empty for an unknown learner as well as for one without a key. */
  Optional<byte[]> findHash(UUID learnerId);
}
