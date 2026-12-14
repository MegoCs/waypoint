package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.GoalKind;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.goal.RequirementOrigin;
import io.github.megocs.waypoint.skill.Proficiency;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcLearnerRepository implements LearnerRepository {

  private static final String SELECT_LEARNER =
      """
      select id, version, created_at, display_name, weekly_hours,
             goal_kind, goal_title, goal_description, goal_source, goal_summary, goal_notice
      from learner
      where id = :id
      """;

  private final JdbcClient jdbc;
  private final Clock clock;

  JdbcLearnerRepository(JdbcClient jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Override
  public Optional<Learner> findById(UUID id) {
    return find(SELECT_LEARNER, id);
  }

  @Override
  public Optional<Learner> findByIdForUpdate(UUID id) {
    return find(SELECT_LEARNER + " for update", id);
  }

  /**
   * Reads the learner's row, and with it the version, before the rows that belong to it. Each
   * statement sees the latest commit, so in the other order a change committed in between would
   * pair old children with the new version, and the next update would silently undo that change.
   */
  private Optional<Learner> find(String sql, UUID id) {
    return jdbc.sql(sql)
        .param("id", id)
        .query((rs, rowNum) ->
            new LearnerRow(
                rs.getObject("id", UUID.class),
                rs.getInt("version"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getString("display_name"),
                rs.getInt("weekly_hours"),
                goalOf(rs),
                goalAnalysisOf(rs)))
        .optional()
        .map(row ->
            Learner.restore(
                row.id(),
                row.version(),
                row.createdAt(),
                row.displayName(),
                row.weeklyHours(),
                findSkills(id),
                row.goal(),
                row.goalAnalysis(),
                findRequirements(id),
                findWaivedSkills(id)));
  }

  private record LearnerRow(
      UUID id,
      int version,
      Instant createdAt,
      String displayName,
      int weeklyHours,
      @Nullable Goal goal,
      @Nullable GoalAnalysis goalAnalysis) {}

  private List<LearnerSkill> findSkills(UUID learnerId) {
    return jdbc.sql(
            """
            select skill_id, level, years_experience
            from learner_skill
            where learner_id = :id
            order by skill_id
            """)
        .param("id", learnerId)
        .query((rs, rowNum) ->
            new LearnerSkill(
                rs.getInt("skill_id"),
                Proficiency.valueOf(rs.getString("level")),
                rs.getBigDecimal("years_experience")))
        .list();
  }

  private List<Requirement> findRequirements(UUID learnerId) {
    return jdbc.sql(
            """
            select skill_id, target_level, origin, rationale
            from goal_requirement
            where learner_id = :id
            order by skill_id
            """)
        .param("id", learnerId)
        .query((rs, rowNum) ->
            new Requirement(
                rs.getInt("skill_id"),
                Proficiency.valueOf(rs.getString("target_level")),
                RequirementOrigin.valueOf(rs.getString("origin")),
                rs.getString("rationale")))
        .list();
  }

  private List<Integer> findWaivedSkills(UUID learnerId) {
    return jdbc.sql("select skill_id from waived_skill where learner_id = :id order by skill_id")
        .param("id", learnerId)
        .query(Integer.class)
        .list();
  }

  private static @Nullable Goal goalOf(ResultSet rs) throws SQLException {
    String kind = rs.getString("goal_kind");
    if (kind == null) {
      return null;
    }
    String description = rs.getString("goal_description");
    return new Goal(
        GoalKind.valueOf(kind), rs.getString("goal_title"), description == null ? "" : description);
  }

  private static @Nullable GoalAnalysis goalAnalysisOf(ResultSet rs) throws SQLException {
    String source = rs.getString("goal_source");
    if (source == null) {
      return null;
    }
    String summary = rs.getString("goal_summary");
    return new GoalAnalysis(
        GoalAnalysis.Source.valueOf(source),
        summary == null ? "" : summary,
        rs.getString("goal_notice"));
  }

  @Override
  public List<Summary> findAllSummaries() {
    return jdbc.sql(
            """
            select id, display_name, goal_title, created_at
            from learner
            order by lower(display_name), created_at
            """)
        .query((rs, rowNum) ->
            new Summary(
                rs.getObject("id", UUID.class),
                rs.getString("display_name"),
                rs.getString("goal_title"),
                rs.getTimestamp("created_at").toInstant()))
        .list();
  }

  @Override
  public void insert(Learner learner) {
    jdbc.sql(
            """
            insert into learner (id, display_name, weekly_hours, goal_kind, goal_title,
                                 goal_description, goal_source, goal_summary, goal_notice,
                                 version, created_at, updated_at)
            values (:id, :displayName, :weeklyHours, :goalKind, :goalTitle,
                    :goalDescription, :goalSource, :goalSummary, :goalNotice,
                    0, :createdAt, :createdAt)
            """)
        .param("id", learner.id())
        .param("createdAt", Timestamp.from(learner.createdAt()))
        .params(profileColumns(learner))
        .update();
    insertChildren(learner);
  }

  @Override
  public void update(Learner learner) {
    int updated =
        jdbc.sql(
                """
                update learner
                set display_name = :displayName,
                    weekly_hours = :weeklyHours,
                    goal_kind = :goalKind,
                    goal_title = :goalTitle,
                    goal_description = :goalDescription,
                    goal_source = :goalSource,
                    goal_summary = :goalSummary,
                    goal_notice = :goalNotice,
                    version = version + 1,
                    updated_at = :now
                where id = :id and version = :version
                """)
            .param("id", learner.id())
            .param("version", learner.version())
            .param("now", Timestamp.from(Instant.now(clock)))
            .params(profileColumns(learner))
            .update();
    if (updated == 0) {
      throw new StaleLearnerException(learner.id());
    }
    // The child sets are small and owned by the learner, so they are rewritten as a whole.
    jdbc.sql("delete from learner_skill where learner_id = :id").param("id", learner.id()).update();
    jdbc.sql("delete from goal_requirement where learner_id = :id")
        .param("id", learner.id())
        .update();
    jdbc.sql("delete from waived_skill where learner_id = :id").param("id", learner.id()).update();
    insertChildren(learner);
  }

  @Override
  public boolean deleteById(UUID id) {
    return jdbc.sql("delete from learner where id = :id").param("id", id).update() > 0;
  }

  private static Map<String, @Nullable Object> profileColumns(Learner learner) {
    var columns = new HashMap<String, @Nullable Object>();
    columns.put("displayName", learner.displayName());
    columns.put("weeklyHours", learner.weeklyHours());
    columns.put("goalKind", learner.goal().map(goal -> goal.kind().name()).orElse(null));
    columns.put("goalTitle", learner.goal().map(Goal::title).orElse(null));
    columns.put("goalDescription", learner.goal().map(Goal::description).orElse(null));
    columns.put(
        "goalSource",
        learner.goalAnalysis().map(analysis -> analysis.source().name()).orElse(null));
    columns.put("goalSummary", learner.goalAnalysis().map(GoalAnalysis::summary).orElse(null));
    columns.put("goalNotice", learner.goalAnalysis().map(GoalAnalysis::notice).orElse(null));
    return columns;
  }

  private void insertChildren(Learner learner) {
    for (LearnerSkill skill : learner.skills()) {
      jdbc.sql(
              """
              insert into learner_skill (learner_id, skill_id, level, years_experience)
              values (:learnerId, :skillId, :level, :years)
              """)
          .param("learnerId", learner.id())
          .param("skillId", skill.skillId())
          .param("level", skill.level().name())
          .param("years", skill.yearsOfExperience())
          .update();
    }
    for (Requirement requirement : learner.requirements()) {
      jdbc.sql(
              """
              insert into goal_requirement (learner_id, skill_id, target_level, origin, rationale)
              values (:learnerId, :skillId, :targetLevel, :origin, :rationale)
              """)
          .param("learnerId", learner.id())
          .param("skillId", requirement.skillId())
          .param("targetLevel", requirement.targetLevel().name())
          .param("origin", requirement.origin().name())
          .param("rationale", requirement.rationale())
          .update();
    }
    for (int skillId : learner.waivedSkills()) {
      jdbc.sql("insert into waived_skill (learner_id, skill_id) values (:learnerId, :skillId)")
          .param("learnerId", learner.id())
          .param("skillId", skillId)
          .update();
    }
  }
}
