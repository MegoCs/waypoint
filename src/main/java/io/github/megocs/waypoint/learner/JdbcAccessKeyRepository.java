package io.github.megocs.waypoint.learner;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAccessKeyRepository implements AccessKeyRepository {

  private final JdbcClient jdbc;

  JdbcAccessKeyRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void insert(UUID learnerId, byte[] keyHash) {
    jdbc.sql(
            """
            insert into learner_access_key (learner_id, key_hash)
            values (:learnerId, :keyHash)
            """)
        .param("learnerId", learnerId)
        .param("keyHash", keyHash)
        .update();
  }

  @Override
  public Optional<byte[]> findHash(UUID learnerId) {
    return jdbc.sql(
            """
            select key_hash
            from learner_access_key
            where learner_id = :learnerId
            """)
        .param("learnerId", learnerId)
        .query((rs, rowNum) -> rs.getBytes("key_hash"))
        .optional();
  }
}
