package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.skill.Proficiency;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcPathRepository implements PathRepository {

  private static final String SELECT_PATH =
      """
      select id, learner_id, created_at, revision
      from learning_path
      where learner_id = :learnerId
      """;

  private final JdbcClient jdbc;
  private final JsonMapper json;
  private final Clock clock;

  JdbcPathRepository(JdbcClient jdbc, JsonMapper json, Clock clock) {
    this.jdbc = jdbc;
    this.json = json;
    this.clock = clock;
  }

  @Override
  public Optional<LearningPath> findByLearnerId(UUID learnerId) {
    return find(SELECT_PATH, learnerId);
  }

  @Override
  public Optional<LearningPath> findByLearnerIdForUpdate(UUID learnerId) {
    return find(SELECT_PATH + " for update", learnerId);
  }

  private Optional<LearningPath> find(String sql, UUID learnerId) {
    record PathRow(UUID id, UUID learnerId, Instant createdAt, int revision) {}
    return jdbc.sql(sql)
        .param("learnerId", learnerId)
        .query((rs, rowNum) ->
            new PathRow(
                rs.getObject("id", UUID.class),
                rs.getObject("learner_id", UUID.class),
                rs.getTimestamp("created_at").toInstant(),
                rs.getInt("revision")))
        .optional()
        .map(row ->
            LearningPath.restore(
                row.id(), row.learnerId(), row.createdAt(), row.revision(), findSteps(row.id())));
  }

  private List<PathStep> findSteps(UUID pathId) {
    return jdbc.sql(
            """
            select id, skill_id, to_level, base_hours, estimated_hours, status, completed_at,
                   added_in_revision, guidance
            from path_step
            where path_id = :pathId
            order by position
            """)
        .param("pathId", pathId)
        .query(this::toStep)
        .list();
  }

  private PathStep toStep(ResultSet rs, int rowNum) throws SQLException {
    Timestamp completedAt = rs.getTimestamp("completed_at");
    return new PathStep(
        rs.getObject("id", UUID.class),
        rs.getInt("skill_id"),
        Proficiency.valueOf(rs.getString("to_level")),
        rs.getInt("base_hours"),
        rs.getInt("estimated_hours"),
        PathStep.Status.valueOf(rs.getString("status")),
        completedAt == null ? null : completedAt.toInstant(),
        rs.getInt("added_in_revision"),
        json.readValue(rs.getString("guidance"), StepGuidance.class));
  }

  @Override
  public void save(LearningPath path) {
    Timestamp now = Timestamp.from(Instant.now(clock));
    jdbc.sql(
            """
            insert into learning_path (id, learner_id, revision, created_at, updated_at)
            values (:id, :learnerId, :revision, :createdAt, :now)
            on conflict (id) do update set revision = excluded.revision, updated_at = excluded.updated_at
            """)
        .param("id", path.id())
        .param("learnerId", path.learnerId())
        .param("revision", path.revision())
        .param("createdAt", Timestamp.from(path.createdAt()))
        .param("now", now)
        .update();

    // Steps that left the path go first, so a step re-planned under a new id never collides with
    // the row it replaces on (path_id, skill_id, to_level).
    List<UUID> keptIds = path.steps().stream().map(PathStep::id).toList();
    if (keptIds.isEmpty()) {
      jdbc.sql("delete from path_step where path_id = :pathId").param("pathId", path.id()).update();
    } else {
      jdbc.sql("delete from path_step where path_id = :pathId and id not in (:keptIds)")
          .param("pathId", path.id())
          .param("keptIds", keptIds)
          .update();
    }

    int position = 0;
    for (PathStep step : path.steps()) {
      jdbc.sql(
              """
              insert into path_step (id, path_id, position, skill_id, to_level, base_hours,
                                     estimated_hours, status, completed_at, added_in_revision, guidance)
              values (:id, :pathId, :position, :skillId, :toLevel, :baseHours,
                      :estimatedHours, :status, :completedAt, :addedInRevision, :guidance::jsonb)
              on conflict (id) do update
              set position = excluded.position,
                  estimated_hours = excluded.estimated_hours,
                  status = excluded.status,
                  completed_at = excluded.completed_at,
                  guidance = excluded.guidance
              """)
          .param("id", step.id())
          .param("pathId", path.id())
          .param("position", position++)
          .param("skillId", step.skillId())
          .param("toLevel", step.toLevel().name())
          .param("baseHours", step.baseHours())
          .param("estimatedHours", step.estimatedHours())
          .param("status", step.status().name())
          .param(
              "completedAt", step.completedAt() == null ? null : Timestamp.from(step.completedAt()))
          .param("addedInRevision", step.addedInRevision())
          .param("guidance", json.writeValueAsString(step.guidance()))
          .update();
    }

    for (PathChange change : path.drainUnsavedChanges()) {
      jdbc.sql(
              """
              insert into path_change (path_id, revision, kind, skill_id, to_level, reason, occurred_at)
              values (:pathId, :revision, :kind, :skillId, :toLevel, :reason, :occurredAt)
              """)
          .param("pathId", path.id())
          .param("revision", change.revision())
          .param("kind", change.kind().name())
          .param("skillId", change.skillId())
          .param("toLevel", change.toLevel() == null ? null : change.toLevel().name())
          .param("reason", change.reason())
          .param("occurredAt", Timestamp.from(change.occurredAt()))
          .update();
    }
  }

  @Override
  public List<PathChange> findRecentChanges(UUID pathId, int limit) {
    return jdbc.sql(
            """
            select revision, kind, skill_id, to_level, reason, occurred_at
            from path_change
            where path_id = :pathId
            order by id desc
            limit :limit
            """)
        .param("pathId", pathId)
        .param("limit", limit)
        .query((rs, rowNum) -> {
          String toLevel = rs.getString("to_level");
          return new PathChange(
              rs.getInt("revision"),
              PathChange.Kind.valueOf(rs.getString("kind")),
              rs.getObject("skill_id", Integer.class),
              toLevel == null ? null : Proficiency.valueOf(toLevel),
              rs.getString("reason"),
              rs.getTimestamp("occurred_at").toInstant());
        })
        .list();
  }
}
